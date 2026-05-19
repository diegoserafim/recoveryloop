package app.recovery.loop.api.report;

import java.util.ArrayList;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;

import org.springframework.stereotype.Service;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
class HealthDataBatchSummaryExtractor {

	private static final int MAX_BATCHES = 12;
	private static final int MAX_ARRAY_ITEMS_PER_BATCH = 250;
	private static final int MAX_METRIC_TYPES = 20;
	private static final int MAX_SAMPLES = 16;
	private static final Set<String> METRIC_NAME_FIELDS = Set.of(
			"metricType",
			"type",
			"name",
			"identifier",
			"dataType",
			"quantityType",
			"category",
			"metric");
	private static final Set<String> VALUE_FIELDS = Set.of(
			"value",
			"qty",
			"quantity",
			"numericValue",
			"count",
			"duration",
			"total",
			"sum");

	private final ObjectMapper objectMapper;

	HealthDataBatchSummaryExtractor(ObjectMapper objectMapper) {
		this.objectMapper = objectMapper;
	}

	Map<String, Object> summarize(List<HealthDataBatch> batches, LocalDate reportDate, ZoneId zoneId) {
		Map<String, Object> summary = new LinkedHashMap<>();
		Map<String, Integer> metricCounts = new LinkedHashMap<>();
		Map<String, MetricStats> todayStats = new LinkedHashMap<>();
		Map<String, Map<LocalDate, MetricStats>> historyStats = new LinkedHashMap<>();
		List<Map<String, Object>> batchSummaries = new ArrayList<>();
		List<Map<String, Object>> samples = new ArrayList<>();
		int parsedBatches = 0;
		int parseFailures = 0;
		int approximateRecords = 0;

		for (HealthDataBatch batch : batches.stream().limit(MAX_BATCHES).toList()) {
			try {
				JsonNode payload = objectMapper.readTree(batch.getPayloadJson());
				LocalDate batchDate = LocalDate.ofInstant(batch.getReceivedAt(), zoneId);
				BatchSummary batchSummary = inspectBatch(
						batch,
						payload,
						metricCounts,
						samples,
						todayStats,
						historyStats,
						reportDate,
						batchDate);
				batchSummaries.add(batchSummary.asMap());
				approximateRecords += batchSummary.approximateRecords();
				parsedBatches++;
			} catch (JacksonException | IllegalArgumentException ex) {
				parseFailures++;
			}
		}

		summary.put("batchesAnalisados", parsedBatches);
		summary.put("batchesComErroDeLeitura", parseFailures);
		summary.put("registrosAproximados", approximateRecords);
		summary.put("tiposDeMetricasDetectados", limitMetricCounts(metricCounts));
		summary.put("amostrasConsolidadas", samples);
		summary.put("indicadoresDoDia", statsByCategory(todayStats));
		summary.put("comparativoHistorico", compareWithHistory(todayStats, historyStats, reportDate));
		summary.put("dadosAusentesOuLimitados", missingDataNotes(metricCounts));
		summary.put("batches", batchSummaries);
		return summary;
	}

	Map<String, Object> summarize(List<HealthDataBatch> batches) {
		LocalDate reportDate = batches.stream()
				.findFirst()
				.map(batch -> LocalDate.ofInstant(batch.getReceivedAt(), ZoneId.systemDefault()))
				.orElse(LocalDate.now());
		return summarize(batches, reportDate, ZoneId.systemDefault());
	}

	List<String> observations(Map<String, Object> healthDataSummary) {
		List<String> observations = new ArrayList<>();
		Object records = healthDataSummary.get("registrosAproximados");
		if (records instanceof Integer count && count > 0) {
			observations.add(count + " registro(s) aproximados detectados nos payloads de saude.");
		}

		Object metricTypes = healthDataSummary.get("tiposDeMetricasDetectados");
		if (metricTypes instanceof Map<?, ?> metrics && !metrics.isEmpty()) {
			observations.add("Metricas detectadas nos payloads: " + metrics.keySet().stream()
					.limit(8)
					.map(String::valueOf)
					.toList() + ".");
		}
		return observations;
	}

	private BatchSummary inspectBatch(
			HealthDataBatch batch,
			JsonNode payload,
			Map<String, Integer> metricCounts,
			List<Map<String, Object>> samples,
			Map<String, MetricStats> todayStats,
			Map<String, Map<LocalDate, MetricStats>> historyStats,
			LocalDate reportDate,
			LocalDate batchDate) {
		Set<String> topLevelKeys = payload.isObject() ? new LinkedHashSet<>(payload.propertyNames()) : Set.of();
		BatchAccumulator accumulator = new BatchAccumulator();
		inspectNode(payload, "$", accumulator, metricCounts, samples, todayStats, historyStats, reportDate, batchDate, 0);

		Map<String, Object> summary = new LinkedHashMap<>();
		summary.put("batchId", batch.getId());
		summary.put("receivedAt", batch.getReceivedAt());
		summary.put("rootType", payload.getNodeType().name());
		summary.put("topLevelKeys", topLevelKeys.stream().limit(12).toList());
		summary.put("arrayPaths", accumulator.arrayPaths().stream().limit(12).toList());
		summary.put("approximateRecords", accumulator.approximateRecords());
		return new BatchSummary(summary, accumulator.approximateRecords());
	}

	private void inspectNode(
			JsonNode node,
			String path,
			BatchAccumulator accumulator,
			Map<String, Integer> metricCounts,
			List<Map<String, Object>> samples,
			Map<String, MetricStats> todayStats,
			Map<String, Map<LocalDate, MetricStats>> historyStats,
			LocalDate reportDate,
			LocalDate batchDate,
			int depth) {
		if (node == null || depth > 8) {
			return;
		}

		if (node.isArray()) {
			accumulator.arrayPaths().add(path + "[" + node.size() + "]");
			int objectItems = 0;
			for (int i = 0; i < Math.min(node.size(), MAX_ARRAY_ITEMS_PER_BATCH); i++) {
				JsonNode item = node.get(i);
				if (item != null && item.isObject()) {
					objectItems++;
				}
				inspectNode(item, path + "[]", accumulator, metricCounts, samples, todayStats, historyStats, reportDate, batchDate, depth + 1);
			}
			accumulator.addApproximateRecords(objectItems > 0 ? node.size() : 0);
			return;
		}

		if (node.isObject()) {
			inspectPossibleMetric(node, path, metricCounts, samples, todayStats, historyStats, reportDate, batchDate);
			for (Map.Entry<String, JsonNode> entry : node.properties()) {
				inspectNode(entry.getValue(), path + "." + entry.getKey(), accumulator, metricCounts, samples, todayStats, historyStats, reportDate, batchDate, depth + 1);
			}
		}
	}

	private void inspectPossibleMetric(
			JsonNode item,
			String path,
			Map<String, Integer> metricCounts,
			List<Map<String, Object>> samples,
			Map<String, MetricStats> todayStats,
			Map<String, Map<LocalDate, MetricStats>> historyStats,
			LocalDate reportDate,
			LocalDate batchDate) {
		String metricName = metricName(item);
		if (metricName == null) {
			return;
		}

		metricCounts.merge(metricName, 1, Integer::sum);
		metricValue(item).ifPresent(value -> {
			String category = metricCategory(metricName);
			if (reportDate.equals(batchDate)) {
				todayStats.computeIfAbsent(category, key -> new MetricStats()).add(metricName, value, unit(item));
			} else {
				historyStats.computeIfAbsent(category, key -> new LinkedHashMap<>())
						.computeIfAbsent(batchDate, key -> new MetricStats())
						.add(metricName, value, unit(item));
			}
		});
		if (samples.size() >= MAX_SAMPLES) {
			return;
		}

		Map<String, Object> sample = new LinkedHashMap<>();
		sample.put("path", path);
		sample.put("metric", metricName);
		putIfPresent(sample, "value", item, "value", "qty", "quantity", "numericValue");
		putIfPresent(sample, "unit", item, "unit");
		putIfPresent(sample, "start", item, "start", "startTime", "date", "timestamp");
		putIfPresent(sample, "end", item, "end", "endTime");
		samples.add(sample);
	}

	private java.util.Optional<Double> metricValue(JsonNode item) {
		for (String field : VALUE_FIELDS) {
			JsonNode value = item.get(field);
			if (value != null && value.isNumber()) {
				return java.util.Optional.of(value.asDouble());
			}
			if (value != null && value.isTextual()) {
				try {
					return java.util.Optional.of(Double.parseDouble(value.asText()));
				} catch (NumberFormatException ignored) {
					return java.util.Optional.empty();
				}
			}
		}
		return java.util.Optional.empty();
	}

	private String unit(JsonNode item) {
		JsonNode unit = item.get("unit");
		return unit != null && unit.isValueNode() ? unit.asText() : null;
	}

	private String metricCategory(String metricName) {
		String normalized = metricName.toLowerCase();
		if (normalized.contains("sleep") || normalized.contains("sono")) {
			return "sono";
		}
		if (normalized.contains("heart") || normalized.contains("heartrate") || normalized.contains("frequencia")) {
			return "frequenciaCardiaca";
		}
		if (normalized.contains("hrv") || normalized.contains("variability")) {
			return "hrv";
		}
		if (normalized.contains("step") || normalized.contains("passos")) {
			return "passos";
		}
		if (normalized.contains("workout") || normalized.contains("exercise") || normalized.contains("walking")
				|| normalized.contains("walk") || normalized.contains("treino") || normalized.contains("caminhada")) {
			return "atividadeTreino";
		}
		if (normalized.contains("energy") || normalized.contains("calorie")) {
			return "energiaAtiva";
		}
		if (normalized.contains("respiratory") || normalized.contains("oxygen") || normalized.contains("spo2")) {
			return "respiratorio";
		}
		return "outros";
	}

	private Map<String, Object> statsByCategory(Map<String, MetricStats> stats) {
		Map<String, Object> output = new LinkedHashMap<>();
		stats.forEach((category, metricStats) -> output.put(category, metricStats.asMap()));
		return output;
	}

	private Map<String, Object> compareWithHistory(
			Map<String, MetricStats> todayStats,
			Map<String, Map<LocalDate, MetricStats>> historyStats,
			LocalDate reportDate) {
		Map<String, Object> comparison = new LinkedHashMap<>();
		comparison.put("janelaHistoricaDias", 7);
		comparison.put("dataReferencia", reportDate);
		Map<String, Object> categories = new LinkedHashMap<>();
		todayStats.forEach((category, stats) -> {
			List<Double> dailyAverages = historyStats.getOrDefault(category, Map.of()).entrySet().stream()
					.filter(entry -> entry.getKey().isBefore(reportDate))
					.map(entry -> entry.getValue().average())
					.filter(OptionalDouble::isPresent)
					.map(OptionalDouble::getAsDouble)
					.toList();
			Map<String, Object> item = new LinkedHashMap<>();
			item.put("mediaHoje", stats.average().isPresent() ? stats.average().getAsDouble() : null);
			item.put("somaHoje", stats.sum());
			item.put("minHoje", stats.min());
			item.put("maxHoje", stats.max());
			item.put("diasHistoricosDisponiveis", dailyAverages.size());
			if (!dailyAverages.isEmpty() && stats.average().isPresent()) {
				double historicalAverage = dailyAverages.stream().mapToDouble(Double::doubleValue).average().orElse(0);
				double todayAverage = stats.average().getAsDouble();
				item.put("mediaHistorica", historicalAverage);
				item.put("diferencaPercentualMedia", historicalAverage == 0 ? null : ((todayAverage - historicalAverage) / historicalAverage) * 100);
			}
			categories.put(category, item);
		});
		comparison.put("categorias", categories);
		return comparison;
	}

	private List<String> missingDataNotes(Map<String, Integer> metricCounts) {
		List<String> notes = new ArrayList<>();
		Set<String> categories = new LinkedHashSet<>();
		metricCounts.keySet().forEach(metric -> categories.add(metricCategory(metric)));
		for (String expected : List.of("sono", "frequenciaCardiaca", "hrv", "passos", "atividadeTreino")) {
			if (!categories.contains(expected)) {
				notes.add("Sem dados detectados para " + expected + " no payload analisado.");
			}
		}
		return notes;
	}

	private String metricName(JsonNode item) {
		for (String field : METRIC_NAME_FIELDS) {
			JsonNode value = item.get(field);
			if (value != null && value.isTextual() && !value.asText().isBlank() && value.asText().length() <= 120) {
				return value.asText();
			}
		}
		return null;
	}

	private void putIfPresent(Map<String, Object> target, String outputField, JsonNode item, String... sourceFields) {
		for (String sourceField : sourceFields) {
			JsonNode value = item.get(sourceField);
			if (value != null && value.isValueNode() && !value.asText().isBlank()) {
				target.put(outputField, value.asText());
				return;
			}
		}
	}

	private Map<String, Integer> limitMetricCounts(Map<String, Integer> metricCounts) {
		Map<String, Integer> limited = new LinkedHashMap<>();
		metricCounts.entrySet().stream()
				.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
				.limit(MAX_METRIC_TYPES)
				.forEach(entry -> limited.put(entry.getKey(), entry.getValue()));
		return limited;
	}

	private record BatchSummary(Map<String, Object> asMap, int approximateRecords) {
	}

	private static class BatchAccumulator {

		private final List<String> arrayPaths = new ArrayList<>();
		private int approximateRecords;

		List<String> arrayPaths() {
			return arrayPaths;
		}

		int approximateRecords() {
			return approximateRecords;
		}

		void addApproximateRecords(int count) {
			approximateRecords += count;
		}
	}

	private static class MetricStats {

		private final Set<String> metricNames = new LinkedHashSet<>();
		private String unit;
		private int count;
		private double sum;
		private Double min;
		private Double max;

		void add(String metricName, double value, String unit) {
			metricNames.add(metricName);
			if (this.unit == null && unit != null && !unit.isBlank()) {
				this.unit = unit;
			}
			count++;
			sum += value;
			min = min == null ? value : Math.min(min, value);
			max = max == null ? value : Math.max(max, value);
		}

		OptionalDouble average() {
			return count == 0 ? OptionalDouble.empty() : OptionalDouble.of(sum / count);
		}

		double sum() {
			return sum;
		}

		Double min() {
			return min;
		}

		Double max() {
			return max;
		}

		Map<String, Object> asMap() {
			Map<String, Object> output = new LinkedHashMap<>();
			output.put("metricas", metricNames.stream().limit(8).toList());
			output.put("amostras", count);
			output.put("unidade", unit);
			output.put("soma", sum);
			output.put("media", average().isPresent() ? average().getAsDouble() : null);
			output.put("min", min);
			output.put("max", max);
			return output;
		}
	}
}
