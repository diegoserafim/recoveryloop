package app.recovery.loop.api.ingestion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class HealthMetricSampleExtractionService {

	private static final Logger LOGGER = LoggerFactory.getLogger(HealthMetricSampleExtractionService.class);

	private static final DateTimeFormatter HEALTH_AUTO_EXPORT_DATE_TIME = new DateTimeFormatterBuilder()
			.parseCaseInsensitive()
			.appendPattern("yyyy-MM-dd HH:mm:ss Z")
			.toFormatter(Locale.ROOT);
	private static final Set<String> VALUE_FIELDS = Set.of("qty", "value", "quantity", "numericValue", "count", "duration", "total", "sum");
	private static final Set<String> START_FIELDS = Set.of("start", "startTime", "startDate", "start_time", "date", "timestamp");
	private static final Set<String> END_FIELDS = Set.of("end", "endTime", "endDate", "end_time");
	private static final Set<String> METRIC_NAME_FIELDS = Set.of("name", "metricType", "type", "identifier", "dataType", "quantityType", "category", "metric");
	private static final Map<String, String> SLEEP_PHASE_FIELDS = Map.of(
			"rem", "sleep_rem",
			"core", "sleep_core",
			"deep", "sleep_deep",
			"awake", "sleep_awake",
			"inBed", "sleep_in_bed");

	private final HealthMetricSampleRepository sampleRepository;
	private final ObjectMapper objectMapper;

	HealthMetricSampleExtractionService(
			HealthMetricSampleRepository sampleRepository,
			ObjectMapper objectMapper) {
		this.sampleRepository = sampleRepository;
		this.objectMapper = objectMapper;
	}

	@Transactional
	public ExtractionResult extractAndSave(HealthDataBatch batch) {
		JsonNode payload = readPayload(batch);
		ExtractionResult extracted = extract(batch, payload);
		sampleRepository.deleteByBatchId(batch.getId());
		List<HealthMetricSample> samplesToSave = idempotentSamples(extracted.samples());
		if (!samplesToSave.isEmpty()) {
			sampleRepository.saveAll(samplesToSave);
		}
		LOGGER.info("Health Auto Export samples extracted. batchId={} topLevelKeys={} metricTypesDetected={} extracted={} saved={}",
				batch.getId(),
				extracted.topLevelKeys(),
				extracted.metricTypesDetected(),
				extracted.extractedCount(),
				samplesToSave.size());
		LOGGER.info("Health Auto Export metric extraction details. batchId={} samplesByMetricType={} emptyMetricTypes={} missingCoreMetricTypes={}",
				batch.getId(),
				extracted.samplesByMetricType(),
				extracted.emptyMetricTypes(),
				missingCoreMetricTypes(extracted.metricTypesDetected()));
		return extracted.withSavedCount(samplesToSave.size());
	}

	private List<HealthMetricSample> idempotentSamples(List<HealthMetricSample> samples) {
		if (samples.isEmpty()) {
			return samples;
		}
		List<String> hashes = samples.stream().map(HealthMetricSample::getSampleHash).distinct().toList();
		Set<String> existingHashes = new LinkedHashSet<>(sampleRepository.findExistingSampleHashes(hashes));
		Set<String> seenInBatch = new LinkedHashSet<>();
		List<HealthMetricSample> result = samples.stream()
				.filter(sample -> !existingHashes.contains(sample.getSampleHash()))
				.filter(sample -> seenInBatch.add(sample.getSampleHash()))
				.toList();
		LOGGER.info("Health Auto Export idempotency filter applied. extracted={} alreadyStored={} duplicateInBatch={} saved={}",
				samples.size(),
				existingHashes.size(),
				samples.size() - existingHashes.size() - result.size(),
				result.size());
		return result;
	}

	public ExtractionResult preview(HealthDataBatch batch) {
		return extract(batch, readPayload(batch));
	}

	private JsonNode readPayload(HealthDataBatch batch) {
		try {
			return objectMapper.readTree(batch.getPayloadJson());
		} catch (JacksonException ex) {
			throw new IllegalArgumentException("Invalid Health Auto Export payload for batch " + batch.getId(), ex);
		}
	}

	private ExtractionResult extract(HealthDataBatch batch, JsonNode payload) {
		ExtractionContext context = new ExtractionContext(batch, topLevelKeys(payload));
		extractHealthAutoExportMetrics(payload, context);
		extractFallbackMetrics(payload, "$", context, 0);
		return context.result();
	}

	private void extractHealthAutoExportMetrics(JsonNode payload, ExtractionContext context) {
		JsonNode metrics = payload.path("data").path("metrics");
		if (!metrics.isArray()) {
			metrics = payload.path("metrics");
		}
		if (!metrics.isArray()) {
			return;
		}

		for (int metricIndex = 0; metricIndex < metrics.size(); metricIndex++) {
			JsonNode metricNode = metrics.get(metricIndex);
			if (metricNode == null || !metricNode.isObject()) {
				continue;
			}
			String metricName = text(metricNode, "name", "metricType", "type", "identifier").orElse(null);
			if (metricName == null) {
				continue;
			}
			String unit = text(metricNode, "units", "unit").orElse(null);
			JsonNode records = metricNode.path("data");
			if (records.isArray()) {
				if (records.isEmpty()) {
			context.addEmptyMetric(HealthMetricTypeNormalizer.canonicalMetricType(metricName));
			LOGGER.info("Health Auto Export metric sent empty. batchId={} metricName={} canonicalMetricType={}",
							context.batch().getId(), metricName, HealthMetricTypeNormalizer.canonicalMetricType(metricName));
				}
				for (int recordIndex = 0; recordIndex < records.size(); recordIndex++) {
					extractMetricRecord(metricName, unit, records.get(recordIndex), context, "$.data.metrics[" + metricIndex + "].data[" + recordIndex + "]");
				}
			} else {
				extractMetricRecord(metricName, unit, metricNode, context, "$.data.metrics[" + metricIndex + "]");
			}
		}
	}

	private void extractMetricRecord(String metricName, String unit, JsonNode record, ExtractionContext context, String path) {
		if (record == null || !record.isObject()) {
			return;
		}
		String canonicalType = HealthMetricTypeNormalizer.canonicalMetricType(metricName);
		if ("sleep_analysis".equals(canonicalType)) {
			extractSleepRecord(metricName, unit, record, context, path);
			return;
		}

		Optional<BigDecimal> value = numeric(record, VALUE_FIELDS);
		if (value.isEmpty() && record.get("Avg") != null) {
			value = numeric(record, Set.of("Avg"));
		}
		value.ifPresent(numericValue -> context.addSample(
				canonicalType,
				numericValue,
				null,
				unit,
				startTime(record, context.batch().getReceivedAt()),
				endTime(record).orElse(null),
				metadata(metricName, path, record, valueField(record))));
		if ("heart_rate".equals(canonicalType)) {
			addOptionalNumericSample("heart_rate_min", "Min", unit, metricName, record, context, path);
			addOptionalNumericSample("heart_rate_max", "Max", unit, metricName, record, context, path);
		}
	}

	private void addOptionalNumericSample(
			String metricType,
			String field,
			String unit,
			String metricName,
			JsonNode record,
			ExtractionContext context,
			String path) {
		numeric(record, Set.of(field, field.toLowerCase(Locale.ROOT))).ifPresent(value -> context.addSample(
				metricType,
				value,
				null,
				unit,
				startTime(record, context.batch().getReceivedAt()),
				endTime(record).orElse(null),
				metadata(metricName, path, record, field)));
	}

	private void extractSleepRecord(String metricName, String unit, JsonNode record, ExtractionContext context, String path) {
		Instant sleepStart = time(record, Set.of("sleepStart", "inBedStart")).orElse(startTime(record, context.batch().getReceivedAt()));
		Instant sleepEnd = time(record, Set.of("sleepEnd", "inBedEnd")).or(() -> endTime(record)).orElse(null);
		BigDecimal totalSleep = BigDecimal.ZERO;
		boolean hasSleepPhase = false;
		for (Map.Entry<String, String> phase : SLEEP_PHASE_FIELDS.entrySet()) {
			Optional<BigDecimal> value = numeric(record, Set.of(phase.getKey()));
			if (value.isEmpty()) {
				continue;
			}
			hasSleepPhase = true;
			if (!"awake".equals(phase.getKey()) && !"inBed".equals(phase.getKey())) {
				totalSleep = totalSleep.add(value.get());
			}
			context.addSample(
					phase.getValue(),
					value.get(),
					null,
					unit,
					sleepStart,
					sleepEnd,
					metadata(metricName, path, record, phase.getKey()));
		}
		if (hasSleepPhase && totalSleep.compareTo(BigDecimal.ZERO) > 0) {
			context.addSample(
					"sleep_duration",
					totalSleep,
					null,
					unit,
					sleepStart,
					sleepEnd,
					metadata(metricName, path, record, "rem+core+deep"));
			return;
		}
		Optional<String> stage = text(record, "value", "stage", "sleepStage", "category");
		if (stage.isPresent() && sleepEnd != null && sleepEnd.isAfter(sleepStart)) {
			String phaseMetric = sleepPhaseMetric(stage.get());
			if (phaseMetric == null) {
				return;
			}
			BigDecimal hours = BigDecimal.valueOf(Duration.between(sleepStart, sleepEnd).toMinutes())
					.divide(BigDecimal.valueOf(60), 6, RoundingMode.HALF_UP);
			context.addSample(
					phaseMetric,
					hours,
					null,
					"hr",
					sleepStart,
					sleepEnd,
					metadata(metricName, path, record, "durationFromStartEnd"));
			if (!"sleep_awake".equals(phaseMetric) && !"sleep_in_bed".equals(phaseMetric)) {
				context.addSample(
						"sleep_duration",
						hours,
						null,
						"hr",
						sleepStart,
						sleepEnd,
						metadata(metricName, path, record, "durationFromStartEnd"));
			}
		}
	}

	private String sleepPhaseMetric(String rawStage) {
		String normalized = rawStage.toLowerCase(Locale.ROOT);
		if (normalized.contains("rem")) {
			return "sleep_rem";
		}
		if (normalized.contains("deep")) {
			return "sleep_deep";
		}
		if (normalized.contains("core") || normalized.contains("asleep") || normalized.contains("light")) {
			return "sleep_core";
		}
		if (normalized.contains("awake")) {
			return "sleep_awake";
		}
		if (normalized.contains("inbed") || normalized.contains("in_bed")) {
			return "sleep_in_bed";
		}
		return null;
	}

	private void extractFallbackMetrics(JsonNode node, String path, ExtractionContext context, int depth) {
		if (node == null || depth > 8) {
			return;
		}
		if (node.isArray()) {
			for (int i = 0; i < node.size(); i++) {
				extractFallbackMetrics(node.get(i), path + "[" + i + "]", context, depth + 1);
			}
			return;
		}
		if (!node.isObject()) {
			return;
		}

		Optional<String> metricName = metricName(node).or(() -> metricNameFromPath(path));
		Optional<BigDecimal> value = numeric(node, VALUE_FIELDS);
		if (metricName.isPresent() && value.isPresent()) {
			String metricType = HealthMetricTypeNormalizer.canonicalMetricType(metricName.get());
			if (!context.hasEquivalent(metricType, startTime(node, context.batch().getReceivedAt()), value.get())) {
				context.addSample(
						metricType,
						value.get(),
						null,
						text(node, "unit", "units").orElse(null),
						startTime(node, context.batch().getReceivedAt()),
						endTime(node).orElse(null),
						metadata(metricName.get(), path, node, valueField(node)));
			}
		}

		for (Map.Entry<String, JsonNode> entry : node.properties()) {
			extractFallbackMetrics(entry.getValue(), path + "." + entry.getKey(), context, depth + 1);
		}
	}

	private Map<String, Object> metadata(String metricName, String path, JsonNode record, String valueField) {
		Map<String, Object> metadata = new LinkedHashMap<>();
		metadata.put("originalMetricName", metricName);
		metadata.put("path", path);
		metadata.put("valueField", valueField);
		text(record, "source").ifPresent(source -> metadata.put("source", source));
		metadata.put("raw", record);
		return metadata;
	}

	private Set<String> topLevelKeys(JsonNode payload) {
		return payload != null && payload.isObject() ? new LinkedHashSet<>(payload.propertyNames()) : Set.of();
	}

	private Optional<String> metricName(JsonNode node) {
		return text(node, METRIC_NAME_FIELDS.toArray(String[]::new));
	}

	private Optional<String> metricNameFromPath(String path) {
		int lastDot = path.lastIndexOf('.');
		if (lastDot < 0 || lastDot == path.length() - 1) {
			return Optional.empty();
		}
		String candidate = path.substring(lastDot + 1).replaceAll("\\[\\d+\\]$", "");
		return candidate.isBlank() || "$".equals(candidate) || "data".equals(candidate)
				? Optional.empty()
				: Optional.of(candidate);
	}

	private Set<String> missingCoreMetricTypes(Set<String> detected) {
		Set<String> expected = Set.of(
				"sleep_analysis",
				"heart_rate_variability_sdnn",
				"heart_rate",
				"steps",
				"active_energy",
				"urine_events",
				"catheterization_events");
		Set<String> missing = new LinkedHashSet<>(expected);
		missing.removeAll(detected);
		if (detected.stream().anyMatch(metric -> metric.startsWith("sleep_"))) {
			missing.remove("sleep_analysis");
		}
		return missing;
	}

	private Optional<String> text(JsonNode node, String... fields) {
		for (String field : fields) {
			JsonNode value = node.get(field);
			if (value != null && value.isValueNode() && !value.asText().isBlank()) {
				return Optional.of(value.asText());
			}
		}
		return Optional.empty();
	}

	private Optional<BigDecimal> numeric(JsonNode node, Set<String> fields) {
		for (String field : fields) {
			JsonNode value = node.get(field);
			if (value == null || value.isNull()) {
				continue;
			}
			if (value.isNumber()) {
				return Optional.of(BigDecimal.valueOf(value.asDouble()));
			}
			if (value.isTextual()) {
				try {
					return Optional.of(new BigDecimal(value.asText()));
				} catch (NumberFormatException ignored) {
					return Optional.empty();
				}
			}
		}
		return Optional.empty();
	}

	private String valueField(JsonNode node) {
		for (String field : VALUE_FIELDS) {
			if (node.get(field) != null) {
				return field;
			}
		}
		return node.get("Avg") != null ? "Avg" : null;
	}

	private Instant startTime(JsonNode node, Instant fallback) {
		return time(node, START_FIELDS).orElse(fallback);
	}

	private Optional<Instant> endTime(JsonNode node) {
		return time(node, END_FIELDS);
	}

	private Optional<Instant> time(JsonNode node, Set<String> fields) {
		for (String field : fields) {
			JsonNode value = node.get(field);
			if (value == null || !value.isValueNode() || value.asText().isBlank()) {
				continue;
			}
			Optional<Instant> parsed = parseInstant(value.asText());
			if (parsed.isPresent()) {
				return parsed;
			}
		}
		return Optional.empty();
	}

	private Optional<Instant> parseInstant(String value) {
		try {
			return Optional.of(Instant.parse(value));
		} catch (DateTimeParseException ignored) {
		}
		try {
			return Optional.of(OffsetDateTime.parse(value, HEALTH_AUTO_EXPORT_DATE_TIME).toInstant());
		} catch (DateTimeParseException ignored) {
		}
		try {
			return Optional.of(LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC));
		} catch (DateTimeParseException ignored) {
			return Optional.empty();
		}
	}

	private String toJson(Map<String, Object> value) {
		try {
			return objectMapper.writeValueAsString(value);
		} catch (JacksonException ex) {
			throw new IllegalStateException("Could not serialize health metric sample metadata", ex);
		}
	}

	public record ExtractionResult(
			UUID batchId,
			Set<String> topLevelKeys,
			Set<String> metricTypesDetected,
			Map<String, Long> samplesByMetricType,
			Set<String> emptyMetricTypes,
			List<HealthMetricSample> samples,
			int extractedCount,
			int savedCount) {

		ExtractionResult withSavedCount(int savedCount) {
			return new ExtractionResult(batchId, topLevelKeys, metricTypesDetected, samplesByMetricType, emptyMetricTypes, samples, extractedCount, savedCount);
		}
	}

	private class ExtractionContext {

		private final HealthDataBatch batch;
		private final Set<String> topLevelKeys;
		private final Set<String> metricTypesDetected = new LinkedHashSet<>();
		private final Set<String> emptyMetricTypes = new LinkedHashSet<>();
		private final Map<String, Long> samplesByMetricType = new LinkedHashMap<>();
		private final List<HealthMetricSample> samples = new ArrayList<>();

		ExtractionContext(HealthDataBatch batch, Set<String> topLevelKeys) {
			this.batch = batch;
			this.topLevelKeys = topLevelKeys;
		}

		HealthDataBatch batch() {
			return batch;
		}

		void addSample(
				String metricType,
				BigDecimal numericValue,
				String textValue,
				String unit,
				Instant startTime,
				Instant endTime,
				Map<String, Object> metadata) {
			metricTypesDetected.add(metricType);
			samplesByMetricType.merge(metricType, 1L, Long::sum);
			HealthMetricSample sample = new HealthMetricSample();
			sample.setTenantId(batch.getTenantId());
			sample.setPatientProfileId(batch.getPatientProfileId());
			sample.setBatchId(batch.getId());
			sample.setMetricType(metricType);
			sample.setValueNumeric(numericValue);
			sample.setValueText(textValue);
			sample.setUnit(unit);
			sample.setStartTime(startTime);
			sample.setEndTime(endTime != null && endTime.isBefore(startTime) ? startTime : endTime);
			sample.setSource(batch.getSource());
			sample.setRawMetadataJson(toJson(metadata));
			sample.setSampleHash(sampleHash(sample));
			samples.add(sample);
		}

		boolean hasEquivalent(String metricType, Instant startTime, BigDecimal value) {
			return samples.stream().anyMatch(sample -> sample.getMetricType().equals(metricType)
					&& sample.getStartTime().equals(startTime)
					&& value.compareTo(sample.getValueNumeric()) == 0);
		}

		void addEmptyMetric(String metricType) {
			metricTypesDetected.add(metricType);
			emptyMetricTypes.add(metricType);
		}

		ExtractionResult result() {
			return new ExtractionResult(batch.getId(), topLevelKeys, metricTypesDetected, samplesByMetricType, emptyMetricTypes, samples, samples.size(), 0);
		}
	}

	private String sampleHash(HealthMetricSample sample) {
		String raw = sample.getPatientProfileId() + "|"
				+ sample.getMetricType() + "|"
				+ sample.getSource() + "|"
				+ sample.getStartTime() + "|"
				+ (sample.getEndTime() == null ? "" : sample.getEndTime()) + "|"
				+ (sample.getValueNumeric() == null ? "" : sample.getValueNumeric().stripTrailingZeros().toPlainString()) + "|"
				+ (sample.getUnit() == null ? "" : sample.getUnit());
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder(digest.length * 2);
			for (byte value : digest) {
				hex.append(String.format("%02x", value));
			}
			return hex.toString();
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 not available", ex);
		}
	}
}
