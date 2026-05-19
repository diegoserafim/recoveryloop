package app.recovery.loop.api.report;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DailyHealthSummary(
		LocalDate reportDate,
		LocalDate uploadDate,
		String timezone,
		UUID sourcePayloadId,
		int rawRecordCount,
		int parsedRecordCount,
		String activityWindowStart,
		String activityWindowEnd,
		String hrvWindowStart,
		String hrvWindowEnd,
		Map<String, Long> rawRecordCountByMetric,
		Map<String, Long> filteredRecordCountByMetric,
		Map<String, Integer> validDaysUsedInAverages,
		List<String> metricsDetected,
		List<String> missingMetrics,
		List<String> suspiciousMetrics,
		SleepSummary sleepSummary,
		HrvSummary hrvSummary,
		NumericMetricSummary heartRateSummary,
		NumericMetricSummary stepsSummary,
		NumericMetricSummary activeEnergySummary,
		NumericMetricSummary urinarySummary,
		List<String> dataQualityWarnings,
		Map<String, MetricDetection> metricDetections) {

	public DailyHealthSummary(
			LocalDate reportDate,
			String timezone,
			UUID sourcePayloadId,
			int rawRecordCount,
			int parsedRecordCount,
			List<String> metricsDetected,
			List<String> missingMetrics,
			List<String> suspiciousMetrics,
			SleepSummary sleepSummary,
			HrvSummary hrvSummary,
			NumericMetricSummary heartRateSummary,
			NumericMetricSummary stepsSummary,
			NumericMetricSummary activeEnergySummary,
			NumericMetricSummary urinarySummary,
			List<String> dataQualityWarnings,
			Map<String, MetricDetection> metricDetections) {
		this(
				reportDate,
				null,
				timezone,
				sourcePayloadId,
				rawRecordCount,
				parsedRecordCount,
				null,
				null,
				null,
				null,
				Map.of(),
				Map.of(),
				Map.of(),
				metricsDetected,
				missingMetrics,
				suspiciousMetrics,
				sleepSummary,
				hrvSummary,
				heartRateSummary,
				stepsSummary,
				activeEnergySummary,
				urinarySummary,
				dataQualityWarnings,
				metricDetections);
	}
}
