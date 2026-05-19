package app.recovery.loop.api.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record DailyHealthSnapshot(
		LocalDate date,
		Integer sleepTotalMinutes,
		Integer awakeMinutes,
		Integer deepMinutes,
		Integer remMinutes,
		BigDecimal hrvAvg,
		BigDecimal heartRateAvg,
		BigDecimal heartRateMin,
		BigDecimal heartRateMax,
		BigDecimal steps,
		BigDecimal activeEnergy,
		Integer urineEvents,
		Integer catheterizationEvents,
		Map<String, BigDecimal> sevenDayAverages,
		Map<String, MetricDetection> metricsDetected,
		DailyHealthSummary healthSummary) {

	public DailyHealthSnapshot(
			LocalDate date,
			Integer sleepTotalMinutes,
			Integer awakeMinutes,
			Integer deepMinutes,
			Integer remMinutes,
			BigDecimal hrvAvg,
			BigDecimal heartRateAvg,
			BigDecimal heartRateMin,
			BigDecimal heartRateMax,
			BigDecimal steps,
			BigDecimal activeEnergy,
			Integer urineEvents,
			Integer catheterizationEvents,
			Map<String, BigDecimal> sevenDayAverages,
			Map<String, MetricDetection> metricsDetected) {
		this(
				date,
				sleepTotalMinutes,
				awakeMinutes,
				deepMinutes,
				remMinutes,
				hrvAvg,
				heartRateAvg,
				heartRateMin,
				heartRateMax,
				steps,
				activeEnergy,
				urineEvents,
				catheterizationEvents,
				sevenDayAverages,
				metricsDetected,
				null);
	}
}
