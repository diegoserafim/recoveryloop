package app.recovery.loop.api.report;

import java.time.Instant;

public record MetricDetection(
		String metric,
		MetricAvailabilityStatus status,
		long records,
		Instant latestAt,
		String note) {
}
