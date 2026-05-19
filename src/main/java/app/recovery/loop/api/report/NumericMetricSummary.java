package app.recovery.loop.api.report;

import java.math.BigDecimal;
import java.util.List;

public record NumericMetricSummary(
		BigDecimal value,
		BigDecimal sevenDayAvg,
		BigDecimal min,
		BigDecimal max,
		int sampleCount,
		int validDaysForAverage,
		MetricConfidenceLevel confidenceLevel,
		List<String> warnings) {

	public NumericMetricSummary(
			BigDecimal value,
			BigDecimal sevenDayAvg,
			BigDecimal min,
			BigDecimal max,
			int sampleCount,
			MetricConfidenceLevel confidenceLevel,
			List<String> warnings) {
		this(value, sevenDayAvg, min, max, sampleCount, 0, confidenceLevel, warnings);
	}
}
