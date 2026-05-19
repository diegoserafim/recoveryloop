package app.recovery.loop.api.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthMetricTypeNormalizer;
import app.recovery.loop.api.metrics.HealthMetricSample;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class DailyHealthSnapshotService {

	private static final Logger LOGGER = LoggerFactory.getLogger(DailyHealthSnapshotService.class);
	private static final Set<String> EXPECTED_METRICS = Set.of(
			"sleep_duration",
			"sleep_awake",
			"sleep_deep",
			"sleep_rem",
			"heart_rate_variability_sdnn",
			"heart_rate",
			"heart_rate_min",
			"heart_rate_max",
			"steps",
			"active_energy",
			"urine_events",
			"catheterization_events");
	private static final int MIN_HRV_SAMPLES_FOR_VALID_BASELINE_DAY = 3;

	private final ObjectMapper objectMapper = new ObjectMapper();

	DailyHealthSnapshot build(LocalDate reportDate, List<HealthMetricSample> samples, ZoneId zoneId) {
		return build(reportDate, samples, zoneId, List.of());
	}

	DailyHealthSnapshot build(LocalDate reportDate, List<HealthMetricSample> samples, ZoneId zoneId, List<HealthDataBatch> batches) {
		return build(reportDate, null, samples, zoneId, batches);
	}

	DailyHealthSnapshot build(LocalDate reportDate, LocalDate uploadDate, List<HealthMetricSample> samples, ZoneId zoneId, List<HealthDataBatch> batches) {
		ZonedDateTime dayStart = reportDate.atStartOfDay(zoneId);
		ZonedDateTime dayEndExclusive = reportDate.plusDays(1).atStartOfDay(zoneId);
		ZonedDateTime sleepWindowStart = reportDate.atTime(18, 0).atZone(zoneId);
		ZonedDateTime sleepWindowEnd = reportDate.plusDays(1).atTime(12, 0).atZone(zoneId);
		ZonedDateTime hrvWindowStart = dayStart;
		ZonedDateTime hrvWindowEnd = reportDate.plusDays(1).atTime(12, 0).atZone(zoneId);
		List<HealthMetricSample> today = deduplicate(samples.stream()
				.filter(sample -> isWithin(sample.getStartTime(), dayStart.toInstant(), dayEndExclusive.toInstant()))
				.toList());
		List<HealthMetricSample> sleepWindow = deduplicate(samples.stream()
				.filter(sample -> isSleepMetric(sample.getMetricType()))
				.filter(sample -> overlaps(sample, sleepWindowStart.toInstant(), sleepWindowEnd.toInstant()))
				.toList());
		List<HealthMetricSample> hrvWindow = deduplicate(samples.stream()
				.filter(sample -> sample.getMetricType().equals("heart_rate_variability_sdnn"))
				.filter(sample -> isWithin(sample.getStartTime(), hrvWindowStart.toInstant(), hrvWindowEnd.toInstant()))
				.toList());

		List<HealthMetricSample> reportWindowSamples = deduplicate(java.util.stream.Stream.concat(
						java.util.stream.Stream.concat(today.stream(), sleepWindow.stream()),
						hrvWindow.stream())
				.toList());
		Map<String, RawMetricPresence> rawMetricPresence = rawMetricPresence(batches);
		Map<String, MetricDetection> detections = detections(reportDate, samples, reportWindowSamples, zoneId, rawMetricPresence);
		Map<String, BigDecimal> sevenDayAverages = new LinkedHashMap<>();
		BaselineStats sleepBaseline = sleepBaseline(samples, reportDate, zoneId);
		BaselineStats hrvBaseline = hrvBaseline(samples, reportDate, zoneId);
		BaselineStats heartRateBaseline = averageBaseline(samples, reportDate, "heart_rate", 1, zoneId);
		BaselineStats stepsBaseline = totalBaseline(samples, reportDate, "steps", BigDecimal.valueOf(500), zoneId);
		BaselineStats activeEnergyBaseline = totalBaseline(samples, reportDate, "active_energy", BigDecimal.ONE, zoneId);
		putBaseline(sevenDayAverages, "sleepTotalMinutes", sleepBaseline);
		putBaseline(sevenDayAverages, "hrvAvg", hrvBaseline);
		putBaseline(sevenDayAverages, "heartRateAvg", heartRateBaseline);
		putBaseline(sevenDayAverages, "steps", stepsBaseline);
		putBaseline(sevenDayAverages, "activeEnergy", activeEnergyBaseline);

		NumericMetricSummary stepsSummary = numericTotalSummary(today, "steps", stepsBaseline);
		List<String> suspiciousMetrics = new ArrayList<>();
		List<String> dataQualityWarnings = new ArrayList<>();
		if (stepsSummary.value() != null && stepsSummary.value().compareTo(BigDecimal.valueOf(40000)) > 0) {
			suspiciousMetrics.add("steps");
			dataQualityWarnings.add("dados de passos inconsistentes; não foram usados para conclusão");
		}
		if (stepsSummary.value() != null
				&& stepsSummary.sevenDayAvg() != null
				&& stepsSummary.sevenDayAvg().compareTo(BigDecimal.valueOf(500)) < 0
				&& stepsSummary.value().compareTo(BigDecimal.valueOf(10000)) > 0) {
			if (!suspiciousMetrics.contains("steps")) {
				suspiciousMetrics.add("steps");
			}
			dataQualityWarnings.add("passos do dia incompatíveis com a média recente; métrica marcada como suspeita");
		}
		if (suspiciousMetrics.contains("steps")) {
			stepsSummary = new NumericMetricSummary(
					stepsSummary.value(),
					stepsSummary.sevenDayAvg(),
					stepsSummary.min(),
					stepsSummary.max(),
					stepsSummary.sampleCount(),
					MetricConfidenceLevel.SUSPICIOUS,
					List.of("dados de passos inconsistentes; não foram usados para conclusão"));
		}
		SleepSummary sleepSummary = sleepSummary(reportDate, sleepWindow, samples, rawMetricPresence, sleepWindowStart, sleepWindowEnd);
		HrvSummary hrvSummary = hrvSummary(hrvWindow, samples, hrvBaseline);
		if (hrvSummary.confidenceLevel() == MetricConfidenceLevel.LOW) {
			dataQualityWarnings.add("HRV com baixa confiabilidade por quantidade insuficiente de amostras");
		}
		if (sleepSummary.confidenceLevel() == MetricConfidenceLevel.UNAVAILABLE && sleepSummary.absenceReason() != null) {
			dataQualityWarnings.add("sono indisponível: " + sleepSummary.absenceReason());
		}
		NumericMetricSummary heartRateSummary = numericAverageSummary(today, "heart_rate", heartRateBaseline);
		NumericMetricSummary activeEnergySummary = numericTotalSummary(today, "active_energy", activeEnergyBaseline);
		NumericMetricSummary urinarySummary = numericTotalSummary(today, "urine_events", new BaselineStats(null, 0));
		Map<String, Integer> validDaysUsedInAverages = new LinkedHashMap<>();
		validDaysUsedInAverages.put("sleepTotalMinutes", sleepBaseline.validDays());
		validDaysUsedInAverages.put("hrvAvg", hrvBaseline.validDays());
		validDaysUsedInAverages.put("heartRateAvg", heartRateBaseline.validDays());
		validDaysUsedInAverages.put("steps", stepsBaseline.validDays());
		validDaysUsedInAverages.put("activeEnergy", activeEnergyBaseline.validDays());
		UUID sourcePayloadId = batches.stream()
				.map(HealthDataBatch::getRawPayloadId)
				.filter(java.util.Objects::nonNull)
				.findFirst()
				.orElse(null);
		DailyHealthSummary healthSummary = new DailyHealthSummary(
				reportDate,
				uploadDate,
				zoneId.getId(),
				sourcePayloadId,
				rawMetricPresence.values().stream().mapToInt(value -> Math.toIntExact(value.records())).sum(),
				samples.size(),
				dayStart.toString(),
				dayEndExclusive.toString(),
				hrvWindowStart.toString(),
				hrvWindowEnd.toString(),
				rawMetricPresence.entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().records(), (left, right) -> left, LinkedHashMap::new)),
				countsByMetric(today),
				validDaysUsedInAverages,
				detections.values().stream().filter(detection -> detection.status() == MetricAvailabilityStatus.FOUND_TODAY).map(MetricDetection::metric).sorted().toList(),
				detections.values().stream().filter(detection -> detection.status() != MetricAvailabilityStatus.FOUND_TODAY).map(MetricDetection::metric).sorted().toList(),
				suspiciousMetrics,
				sleepSummary,
				hrvSummary,
				heartRateSummary,
				stepsSummary,
				activeEnergySummary,
				urinarySummary,
				dataQualityWarnings,
				detections);

		DailyHealthSnapshot snapshot = new DailyHealthSnapshot(
				reportDate,
				sleepSummary.totalSleepMinutes(),
				sleepSummary.awakeMinutes(),
				sleepSummary.deepMinutes(),
				sleepSummary.remMinutes(),
				hrvSummary.currentAvg(),
				heartRateSummary.value(),
				min(today, "heart_rate_min").orElse(null),
				max(today, "heart_rate_max").orElse(null),
				stepsSummary.confidenceLevel() == MetricConfidenceLevel.SUSPICIOUS ? null : stepsSummary.value(),
				activeEnergySummary.value(),
				integerSum(today, "urine_events"),
				integerSum(today, "catheterization_events"),
				sevenDayAverages,
				detections,
				healthSummary);

		LOGGER.info("Daily health snapshot built. date={} metricsFound={} metricsMissing={} snapshot={}",
				reportDate,
				detections.values().stream().filter(detection -> detection.status() == MetricAvailabilityStatus.FOUND_TODAY).map(MetricDetection::metric).toList(),
				detections.values().stream().filter(detection -> detection.status() != MetricAvailabilityStatus.FOUND_TODAY).map(MetricDetection::metric).toList(),
				snapshot);
		return snapshot;
	}

	private boolean isWithin(Instant instant, Instant startInclusive, Instant endExclusive) {
		return !instant.isBefore(startInclusive) && instant.isBefore(endExclusive);
	}

	private boolean overlaps(HealthMetricSample sample, Instant startInclusive, Instant endExclusive) {
		Instant sampleStart = sample.getStartTime();
		Instant sampleEnd = sample.getEndTime() == null ? sampleStart : sample.getEndTime();
		return sampleStart.isBefore(endExclusive) && !sampleEnd.isBefore(startInclusive);
	}

	private boolean isSleepMetric(String metricType) {
		return metricType != null && metricType.startsWith("sleep_");
	}

	private List<HealthMetricSample> deduplicate(List<HealthMetricSample> samples) {
		Set<String> seen = new HashSet<>();
		List<HealthMetricSample> unique = new ArrayList<>();
		for (HealthMetricSample sample : samples) {
			String key = sample.getMetricType() + "|" + sample.getStartTime() + "|" + sample.getEndTime() + "|" + sample.getValueNumeric() + "|" + sample.getUnit();
			if (seen.add(key)) {
				unique.add(sample);
			}
		}
		return unique;
	}

	private SleepSummary sleepSummary(
			LocalDate reportDate,
			List<HealthMetricSample> sleepWindow,
			List<HealthMetricSample> allSamples,
			Map<String, RawMetricPresence> rawMetricPresence,
			ZonedDateTime sleepWindowStart,
			ZonedDateTime sleepWindowEnd) {
		Integer total = minutes(sleepWindow, "sleep_duration");
		Integer awake = minutes(sleepWindow, "sleep_awake");
		Integer rem = minutes(sleepWindow, "sleep_rem");
		Integer deep = minutes(sleepWindow, "sleep_deep");
		Integer core = minutes(sleepWindow, "sleep_core");
		Instant sleepStart = sleepWindow.stream().map(HealthMetricSample::getStartTime).min(Comparator.naturalOrder()).orElse(null);
		Instant sleepEnd = sleepWindow.stream()
				.map(sample -> sample.getEndTime() == null ? sample.getStartTime() : sample.getEndTime())
				.max(Comparator.naturalOrder())
				.orElse(null);
		List<String> warnings = new ArrayList<>();
		String absenceReason = null;
		MetricConfidenceLevel confidence = sleepWindow.isEmpty() ? MetricConfidenceLevel.UNAVAILABLE : MetricConfidenceLevel.HIGH;
		if (sleepWindow.isEmpty()) {
			boolean anySleep = allSamples.stream().anyMatch(sample -> isSleepMetric(sample.getMetricType()));
			RawMetricPresence rawSleep = rawMetricPresence.get("sleep_analysis");
			if (rawSleep == null) {
				absenceReason = "não havia dados de sono no payload bruto ou na janela de 7 dias";
			} else if (rawSleep.records() == 0) {
				absenceReason = "havia métrica de sono no payload bruto, mas sem registros";
			} else if (anySleep) {
				absenceReason = "havia dados de sono, mas fora da janela analisada de " + reportDate + " 18:00 a " + reportDate.plusDays(1) + " 12:00";
			} else {
				absenceReason = "havia dados brutos de sono, mas não foram reconhecidos pelo parser";
			}
			warnings.add(absenceReason);
		}
		return new SleepSummary(
				sleepWindowStart.toString(),
				sleepWindowEnd.toString(),
				total,
				awake,
				rem,
				deep,
				core,
				sleepStart,
				sleepEnd,
				sleepWindow.size(),
				confidence,
				absenceReason,
				warnings);
	}

	private HrvSummary hrvSummary(List<HealthMetricSample> today, List<HealthMetricSample> allSamples, BaselineStats baseline) {
		List<BigDecimal> values = nonNullValues(today, "heart_rate_variability_sdnn").orElse(List.of());
		BigDecimal currentAvg = values.isEmpty() ? null : average(values);
		BigDecimal min = values.stream().min(BigDecimal::compareTo).orElse(null);
		BigDecimal max = values.stream().max(BigDecimal::compareTo).orElse(null);
		int sampleCount = values.size();
		List<String> warnings = new ArrayList<>();
		MetricConfidenceLevel confidence;
		if (sampleCount == 0) {
			confidence = MetricConfidenceLevel.UNAVAILABLE;
		} else if (sampleCount < 2) {
			confidence = MetricConfidenceLevel.LOW;
			warnings.add("menos de 2 amostras de HRV; não afirmar estabilidade");
		} else {
			confidence = MetricConfidenceLevel.HIGH;
		}
		if (baseline.average() == null && allSamples.stream().anyMatch(sample -> sample.getMetricType().equals("heart_rate_variability_sdnn"))) {
			warnings.add("histórico de HRV insuficiente para comparação robusta");
		}
		return new HrvSummary(currentAvg, baseline.average(), min, max, sampleCount, baseline.validDays(), confidence, warnings);
	}

	private NumericMetricSummary numericAverageSummary(List<HealthMetricSample> today, String metricType, BaselineStats baseline) {
		List<BigDecimal> values = nonNullValues(today, metricType).orElse(List.of());
		return new NumericMetricSummary(
				values.isEmpty() ? null : average(values),
				baseline.average(),
				values.stream().min(BigDecimal::compareTo).orElse(null),
				values.stream().max(BigDecimal::compareTo).orElse(null),
				values.size(),
				baseline.validDays(),
				values.isEmpty() ? MetricConfidenceLevel.UNAVAILABLE : MetricConfidenceLevel.HIGH,
				List.of());
	}

	private NumericMetricSummary numericTotalSummary(List<HealthMetricSample> today, String metricType, BaselineStats baseline) {
		List<BigDecimal> values = nonNullValues(today, metricType).orElse(List.of());
		BigDecimal value = sum(values).orElse(null);
		return new NumericMetricSummary(
				value,
				baseline.average(),
				values.stream().min(BigDecimal::compareTo).orElse(null),
				values.stream().max(BigDecimal::compareTo).orElse(null),
				values.size(),
				baseline.validDays(),
				values.isEmpty() ? MetricConfidenceLevel.UNAVAILABLE : MetricConfidenceLevel.HIGH,
				List.of());
	}

	private Map<String, MetricDetection> detections(
			LocalDate reportDate,
			List<HealthMetricSample> allSamples,
			List<HealthMetricSample> today,
			ZoneId zoneId,
			Map<String, RawMetricPresence> rawMetricPresence) {
		Map<String, MetricDetection> detections = new LinkedHashMap<>();
		for (String metric : EXPECTED_METRICS) {
			List<HealthMetricSample> metricSamples = allSamples.stream()
					.filter(sample -> sample.getMetricType().equals(metric))
					.toList();
			List<HealthMetricSample> metricToday = today.stream()
					.filter(sample -> sample.getMetricType().equals(metric))
					.toList();
			MetricAvailabilityStatus status;
			String note;
			RawMetricPresence rawPresence = rawMetricPresence.get(metric);
			if (!metricToday.isEmpty()) {
				status = MetricAvailabilityStatus.FOUND_TODAY;
				note = "Metric found for report date";
			} else if (!metricSamples.isEmpty()) {
				status = MetricAvailabilityStatus.ONLY_IN_PREVIOUS_DAYS;
				note = "Metric exists in the seven day window but not on " + reportDate;
			} else if (rawPresence != null && rawPresence.records() == 0) {
				status = MetricAvailabilityStatus.SENT_EMPTY;
				note = "Metric was present in the Health Auto Export payload but had no records";
			} else if (rawPresence != null) {
				status = MetricAvailabilityStatus.PARSER_UNRECOGNIZED;
				note = "Metric was present in the Health Auto Export payload but no normalized sample was produced";
			} else {
				status = MetricAvailabilityStatus.NOT_SENT;
				note = "No normalized samples found in the seven day window";
			}
			detections.put(metric, new MetricDetection(
					metric,
					status,
					metricSamples.isEmpty() && rawPresence != null ? rawPresence.records() : metricSamples.size(),
					metricSamples.stream().map(HealthMetricSample::getStartTime).max(Comparator.naturalOrder()).orElse(null),
					note));
		}
		LOGGER.info("Health metrics detection. date={} recordsByMetric={} latestByMetric={} missingMetrics={}",
				reportDate,
				countsByMetric(allSamples),
				latestByMetric(allSamples, zoneId),
				detections.values().stream().filter(detection -> detection.status() == MetricAvailabilityStatus.NOT_SENT).map(MetricDetection::metric).toList());
		return detections;
	}

	private Map<String, RawMetricPresence> rawMetricPresence(List<HealthDataBatch> batches) {
		Map<String, RawMetricPresence> presence = new LinkedHashMap<>();
		for (HealthDataBatch batch : batches) {
			try {
				detectRawMetricPresence(objectMapper.readTree(batch.getPayloadJson()), presence);
			} catch (JacksonException ex) {
				LOGGER.warn("Could not inspect raw payload for metric presence. batchId={}", batch.getId(), ex);
			}
		}
		return presence;
	}

	private void detectRawMetricPresence(JsonNode node, Map<String, RawMetricPresence> presence) {
		if (node == null || node.isNull()) {
			return;
		}
		if (node.isArray()) {
			for (JsonNode item : node) {
				detectRawMetricPresence(item, presence);
			}
			return;
		}
		if (!node.isObject()) {
			return;
		}

		JsonNode metricNameNode = firstText(node, "name", "metricType", "type", "identifier");
		if (metricNameNode != null) {
			registerRawMetric(metricNameNode.asText(), node.path("data"), presence);
		}
		for (Map.Entry<String, JsonNode> entry : node.properties()) {
			registerRawMetric(entry.getKey(), entry.getValue(), presence);
			detectRawMetricPresence(entry.getValue(), presence);
		}
	}

	private JsonNode firstText(JsonNode node, String... fields) {
		for (String field : fields) {
			JsonNode value = node.get(field);
			if (value != null && value.isTextual() && !value.asText().isBlank()) {
				return value;
			}
		}
		return null;
	}

	private void registerRawMetric(String rawMetricName, JsonNode metricPayload, Map<String, RawMetricPresence> presence) {
		String metricType = HealthMetricTypeNormalizer.canonicalMetricType(rawMetricName);
		if (!EXPECTED_METRICS.contains(metricType) && !"sleep_analysis".equals(metricType)) {
			return;
		}
		long records = records(metricPayload);
		if ("sleep_analysis".equals(metricType)) {
			for (String sleepMetric : List.of("sleep_analysis", "sleep_duration", "sleep_awake", "sleep_deep", "sleep_rem")) {
				presence.merge(
						sleepMetric,
						new RawMetricPresence(records),
						(existing, candidate) -> new RawMetricPresence(existing.records() + candidate.records()));
			}
			return;
		}
		presence.merge(
				metricType,
				new RawMetricPresence(records),
				(existing, candidate) -> new RawMetricPresence(existing.records() + candidate.records()));
	}

	private long records(JsonNode metricPayload) {
		if (metricPayload == null || metricPayload.isMissingNode() || metricPayload.isNull()) {
			return 0;
		}
		if (metricPayload.isArray()) {
			return metricPayload.size();
		}
		if (metricPayload.isObject()) {
			JsonNode data = metricPayload.get("data");
			if (data != null && data.isArray()) {
				return data.size();
			}
			return 1;
		}
		return 1;
	}

	private Map<String, Long> countsByMetric(List<HealthMetricSample> samples) {
		Map<String, Long> counts = new LinkedHashMap<>();
		for (HealthMetricSample sample : samples) {
			counts.merge(sample.getMetricType(), 1L, Long::sum);
		}
		return counts;
	}

	private Map<String, LocalDate> latestByMetric(List<HealthMetricSample> samples, ZoneId zoneId) {
		Map<String, LocalDate> latest = new LinkedHashMap<>();
		for (HealthMetricSample sample : samples) {
			LocalDate sampleDate = LocalDate.ofInstant(sample.getStartTime(), zoneId);
			latest.merge(sample.getMetricType(), sampleDate, (existing, candidate) -> candidate.isAfter(existing) ? candidate : existing);
		}
		return latest;
	}

	private void putAverage(
			Map<String, BigDecimal> target,
			String key,
			List<HealthMetricSample> samples,
			Predicate<HealthMetricSample> predicate) {
		List<BigDecimal> values = samples.stream()
				.filter(predicate)
				.map(this::numericValueInPromptUnit)
				.flatMap(Optional::stream)
				.toList();
		if (!values.isEmpty()) {
			target.put(key, average(values));
		}
	}

	private void putDailyTotalAverage(
			Map<String, BigDecimal> target,
			String key,
			List<HealthMetricSample> samples,
			String metricType,
			ZoneId zoneId) {
		Map<LocalDate, List<HealthMetricSample>> byDate = new LinkedHashMap<>();
		for (HealthMetricSample sample : samples) {
			if (sample.getMetricType().equals(metricType)) {
				byDate.computeIfAbsent(LocalDate.ofInstant(sample.getStartTime(), zoneId), ignored -> new ArrayList<>()).add(sample);
			}
		}
		List<BigDecimal> dailyTotals = byDate.values().stream()
				.map(this::deduplicate)
				.map(daySamples -> sum(daySamples, metricType))
				.flatMap(Optional::stream)
				.toList();
		if (!dailyTotals.isEmpty()) {
			target.put(key, average(dailyTotals));
		}
	}

	private void putBaseline(Map<String, BigDecimal> target, String key, BaselineStats baseline) {
		if (baseline.average() != null) {
			target.put(key, baseline.average());
		}
	}

	private BaselineStats totalBaseline(List<HealthMetricSample> samples, LocalDate reportDate, String metricType, BigDecimal minimumDailyTotal, ZoneId zoneId) {
		Map<LocalDate, List<HealthMetricSample>> byDate = samplesByDate(samples, metricType, zoneId);
		List<BigDecimal> validTotals = byDate.entrySet().stream()
				.filter(entry -> entry.getKey().isBefore(reportDate))
				.sorted(Map.Entry.<LocalDate, List<HealthMetricSample>>comparingByKey().reversed())
				.map(entry -> sum(deduplicate(entry.getValue()), metricType).orElse(null))
				.filter(java.util.Objects::nonNull)
				.filter(total -> total.compareTo(minimumDailyTotal) >= 0)
				.limit(7)
				.toList();
		return new BaselineStats(validTotals.isEmpty() ? null : average(validTotals), validTotals.size());
	}

	private BaselineStats averageBaseline(List<HealthMetricSample> samples, LocalDate reportDate, String metricType, int minimumSamples, ZoneId zoneId) {
		Map<LocalDate, List<HealthMetricSample>> byDate = samplesByDate(samples, metricType, zoneId);
		List<BigDecimal> validAverages = byDate.entrySet().stream()
				.filter(entry -> entry.getKey().isBefore(reportDate))
				.sorted(Map.Entry.<LocalDate, List<HealthMetricSample>>comparingByKey().reversed())
				.map(entry -> deduplicate(entry.getValue()))
				.filter(daySamples -> daySamples.size() >= minimumSamples)
				.map(daySamples -> average(daySamples, metricType).orElse(null))
				.filter(java.util.Objects::nonNull)
				.limit(7)
				.toList();
		return new BaselineStats(validAverages.isEmpty() ? null : average(validAverages), validAverages.size());
	}

	private BaselineStats hrvBaseline(List<HealthMetricSample> samples, LocalDate reportDate, ZoneId zoneId) {
		return averageBaseline(samples, reportDate, "heart_rate_variability_sdnn", MIN_HRV_SAMPLES_FOR_VALID_BASELINE_DAY, zoneId);
	}

	private BaselineStats sleepBaseline(List<HealthMetricSample> samples, LocalDate reportDate, ZoneId zoneId) {
		Map<LocalDate, List<HealthMetricSample>> byReportDate = new LinkedHashMap<>();
		for (HealthMetricSample sample : samples) {
			if (!sample.getMetricType().equals("sleep_duration")) {
				continue;
			}
			ZonedDateTime sampleStart = sample.getStartTime().atZone(zoneId);
			LocalDate candidateReportDate = sampleStart.toLocalDate();
			if (sampleStart.toLocalTime().isBefore(java.time.LocalTime.NOON)) {
				candidateReportDate = candidateReportDate.minusDays(1);
			}
			byReportDate.computeIfAbsent(candidateReportDate, ignored -> new ArrayList<>()).add(sample);
		}
		List<BigDecimal> validSleepTotals = byReportDate.entrySet().stream()
				.filter(entry -> entry.getKey().isBefore(reportDate))
				.sorted(Map.Entry.<LocalDate, List<HealthMetricSample>>comparingByKey().reversed())
				.map(entry -> sum(deduplicate(entry.getValue()), "sleep_duration").orElse(null))
				.filter(java.util.Objects::nonNull)
				.filter(total -> total.compareTo(BigDecimal.valueOf(180)) >= 0)
				.limit(7)
				.toList();
		return new BaselineStats(validSleepTotals.isEmpty() ? null : average(validSleepTotals), validSleepTotals.size());
	}

	private Map<LocalDate, List<HealthMetricSample>> samplesByDate(List<HealthMetricSample> samples, String metricType, ZoneId zoneId) {
		Map<LocalDate, List<HealthMetricSample>> byDate = new LinkedHashMap<>();
		for (HealthMetricSample sample : samples) {
			if (sample.getMetricType().equals(metricType)) {
				byDate.computeIfAbsent(LocalDate.ofInstant(sample.getStartTime(), zoneId), ignored -> new ArrayList<>()).add(sample);
			}
		}
		return byDate;
	}

	private Integer minutes(List<HealthMetricSample> samples, String metricType) {
		return sum(samples.stream()
				.filter(sample -> sample.getMetricType().equals(metricType))
				.map(this::numericValueInPromptUnit)
				.flatMap(Optional::stream)
				.toList()).map(BigDecimal::intValue).orElse(null);
	}

	private boolean isSleepDurationMinutes(HealthMetricSample sample) {
		return sample.getMetricType().equals("sleep_duration");
	}

	private Optional<BigDecimal> average(List<HealthMetricSample> samples, String metricType) {
		return nonNullValues(samples, metricType).map(this::average);
	}

	private Optional<BigDecimal> min(List<HealthMetricSample> samples, String metricType) {
		return nonNullValues(samples, metricType).map(values -> values.stream().min(BigDecimal::compareTo).orElse(null));
	}

	private Optional<BigDecimal> max(List<HealthMetricSample> samples, String metricType) {
		return nonNullValues(samples, metricType).map(values -> values.stream().max(BigDecimal::compareTo).orElse(null));
	}

	private Optional<BigDecimal> sum(List<HealthMetricSample> samples, String metricType) {
		return nonNullValues(samples, metricType).flatMap(this::sum);
	}

	private Integer integerSum(List<HealthMetricSample> samples, String metricType) {
		return sum(samples, metricType).map(BigDecimal::intValue).orElse(null);
	}

	private Optional<BigDecimal> fallbackAverage(List<HealthMetricSample> allSamples, List<HealthMetricSample> today, String metricType) {
		return average(excludingToday(allSamples, today), metricType);
	}

	private Optional<BigDecimal> fallbackMin(List<HealthMetricSample> allSamples, List<HealthMetricSample> today, String metricType) {
		return min(excludingToday(allSamples, today), metricType);
	}

	private Optional<BigDecimal> fallbackMax(List<HealthMetricSample> allSamples, List<HealthMetricSample> today, String metricType) {
		return max(excludingToday(allSamples, today), metricType);
	}

	private Optional<BigDecimal> fallbackSum(List<HealthMetricSample> allSamples, List<HealthMetricSample> today, String metricType) {
		return sum(excludingToday(allSamples, today), metricType);
	}

	private List<HealthMetricSample> excludingToday(List<HealthMetricSample> allSamples, List<HealthMetricSample> today) {
		return allSamples.stream().filter(sample -> !today.contains(sample)).toList();
	}

	private Optional<List<BigDecimal>> nonNullValues(List<HealthMetricSample> samples, String metricType) {
		List<BigDecimal> values = samples.stream()
				.filter(sample -> sample.getMetricType().equals(metricType))
				.map(this::numericValueInPromptUnit)
				.flatMap(Optional::stream)
				.toList();
		return values.isEmpty() ? Optional.empty() : Optional.of(values);
	}

	private Optional<BigDecimal> numericValueInPromptUnit(HealthMetricSample sample) {
		if (sample.getValueNumeric() == null) {
			return Optional.empty();
		}
		if (sample.getMetricType().startsWith("sleep_") && "hr".equalsIgnoreCase(sample.getUnit())) {
			return Optional.of(sample.getValueNumeric().multiply(BigDecimal.valueOf(60)));
		}
		return Optional.of(sample.getValueNumeric());
	}

	private BigDecimal average(List<BigDecimal> values) {
		return sum(values)
				.orElse(BigDecimal.ZERO)
				.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
	}

	private Optional<BigDecimal> sum(List<BigDecimal> values) {
		if (values.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(values.stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP));
	}

	private record BaselineStats(BigDecimal average, int validDays) {
	}

	private record RawMetricPresence(long records) {
	}
}
