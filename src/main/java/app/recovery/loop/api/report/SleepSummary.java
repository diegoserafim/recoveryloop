package app.recovery.loop.api.report;

import java.time.Instant;
import java.util.List;

public record SleepSummary(
		String analysisWindowStart,
		String analysisWindowEnd,
		Integer totalSleepMinutes,
		Integer awakeMinutes,
		Integer remMinutes,
		Integer deepMinutes,
		Integer coreMinutes,
		Instant sleepStart,
		Instant sleepEnd,
		int sampleCount,
		MetricConfidenceLevel confidenceLevel,
		String absenceReason,
		List<String> warnings) {
}
