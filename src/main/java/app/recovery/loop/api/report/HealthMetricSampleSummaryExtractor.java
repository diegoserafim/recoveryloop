package app.recovery.loop.api.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

import org.springframework.stereotype.Service;

import app.recovery.loop.api.metrics.HealthMetricSample;

@Service
class HealthMetricSampleSummaryExtractor {

	Map<String, Object> summarize(List<HealthMetricSample> samples, LocalDate reportDate, ZoneId zoneId) {
		Map<String, MetricStats> today = new LinkedHashMap<>();
		Map<String, MetricStats> history = new LinkedHashMap<>();
		Map<String, Long> counts = new LinkedHashMap<>();

		for (HealthMetricSample sample : samples) {
			counts.merge(sample.getMetricType(), 1L, Long::sum);
			if (sample.getValueNumeric() == null) {
				continue;
			}
			LocalDate sampleDate = LocalDate.ofInstant(sample.getStartTime(), zoneId);
			Map<String, MetricStats> target = reportDate.equals(sampleDate) ? today : history;
			target.computeIfAbsent(sample.getMetricType(), key -> new MetricStats())
					.add(sample.getValueNumeric(), sample.getUnit());
		}

		Map<String, Object> summary = new LinkedHashMap<>();
		summary.put("totalSamples", samples.size());
		summary.put("samplesPorMetricType", counts);
		summary.put("indicadoresDoDiaPorMetricType", asMap(today));
		summary.put("historicoPorMetricType", asMap(history));
		summary.put("indicadoresConcretos", concreteIndicators(today));
		return summary;
	}

	private Map<String, Object> concreteIndicators(Map<String, MetricStats> today) {
		Map<String, Object> indicators = new LinkedHashMap<>();
		putMetric(indicators, today, "duracaoSonoHoras", "sleep_duration");
		putMetric(indicators, today, "sonoRemHoras", "sleep_rem");
		putMetric(indicators, today, "sonoProfundoHoras", "sleep_deep");
		putMetric(indicators, today, "hrvSdnnMs", "heart_rate_variability_sdnn");
		putMetric(indicators, today, "frequenciaCardiacaMedia", "heart_rate");
		putMetric(indicators, today, "frequenciaCardiacaRepouso", "resting_heart_rate");
		putMetric(indicators, today, "passos", "steps");
		putMetric(indicators, today, "energiaAtiva", "active_energy");
		putMetric(indicators, today, "exercicio", "exercise");
		putMetric(indicators, today, "distanciaCaminhadaCorrida", "walking_running_distance");
		putMetric(indicators, today, "frequenciaRespiratoria", "respiratory_rate");
		putMetric(indicators, today, "oxigenioNoSangue", "blood_oxygen");
		return indicators;
	}

	private void putMetric(Map<String, Object> target, Map<String, MetricStats> stats, String outputName, String metricType) {
		MetricStats metricStats = stats.get(metricType);
		if (metricStats == null) {
			return;
		}
		target.put(outputName, metricStats.asMap(metricType));
	}

	private Map<String, Object> asMap(Map<String, MetricStats> stats) {
		Map<String, Object> output = new LinkedHashMap<>();
		stats.forEach((metricType, metricStats) -> output.put(metricType, metricStats.asMap(metricType)));
		return output;
	}

	private static boolean isDailyTotalMetric(String metricType) {
		return switch (metricType) {
			case "steps", "active_energy", "exercise", "walking_running_distance", "urine_events", "catheterization_events" -> true;
			default -> false;
		};
	}

	private static class MetricStats {

		private String unit;
		private int count;
		private BigDecimal sum = BigDecimal.ZERO;
		private BigDecimal min;
		private BigDecimal max;

		void add(BigDecimal value, String unit) {
			if (this.unit == null && unit != null && !unit.isBlank()) {
				this.unit = unit;
			}
			count++;
			sum = sum.add(value);
			min = min == null ? value : min.min(value);
			max = max == null ? value : max.max(value);
		}

		OptionalDouble average() {
			return count == 0 ? OptionalDouble.empty() : OptionalDouble.of(sum.doubleValue() / count);
		}

		Map<String, Object> asMap(String metricType) {
			Map<String, Object> output = new LinkedHashMap<>();
			output.put("amostras", count);
			output.put("unidade", unit);
			output.put("soma", sum);
			output.put("media", average().isPresent() ? average().getAsDouble() : null);
			output.put("min", min);
			output.put("max", max);
			output.put("tipoResumo", isDailyTotalMetric(metricType) ? "TOTAL_DIARIO" : "MEDIA_DAS_AMOSTRAS");
			output.put("valorPrincipal", isDailyTotalMetric(metricType) ? sum : average().isPresent() ? BigDecimal.valueOf(average().getAsDouble()) : null);
			return output;
		}
	}
}
