package app.recovery.loop.api.report;

public enum MetricAvailabilityStatus {
	FOUND_TODAY,
	NOT_SENT,
	SENT_EMPTY,
	PARSER_UNRECOGNIZED,
	ONLY_IN_PREVIOUS_DAYS
}
