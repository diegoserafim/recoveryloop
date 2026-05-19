package app.recovery.loop.api.report;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "recoveryloop.reports")
public record DailyReportScheduleProperties(
		boolean dailyEnabled,
		String dailyCron,
		String timezone
) {
}
