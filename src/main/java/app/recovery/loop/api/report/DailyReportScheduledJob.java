package app.recovery.loop.api.report;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class DailyReportScheduledJob {

	private static final Logger LOGGER = LoggerFactory.getLogger(DailyReportScheduledJob.class);

	private final DailyReportScheduleProperties properties;
	private final DailyReportGenerationService dailyReportGenerationService;

	DailyReportScheduledJob(
			DailyReportScheduleProperties properties,
			DailyReportGenerationService dailyReportGenerationService) {
		this.properties = properties;
		this.dailyReportGenerationService = dailyReportGenerationService;
	}

	@Scheduled(
			cron = "${recoveryloop.reports.daily-cron:0 0 8 * * *}",
			zone = "${recoveryloop.reports.timezone:Europe/Lisbon}")
	void generateAndSendDailyReport() {
		if (!properties.dailyEnabled()) {
			LOGGER.info("Scheduled daily report generation is disabled.");
			return;
		}

		LOGGER.info("Starting scheduled daily report generation. cron={} timezone={}",
				properties.dailyCron(), properties.timezone());
		try {
			DailyReportResponse report = dailyReportGenerationService.generateToday();
			LOGGER.info("Scheduled daily report generated. reportId={} reportDate={} status={}",
					report.id(), report.reportDate(), report.status());
		} catch (RuntimeException ex) {
			LOGGER.error("Scheduled daily report generation failed.", ex);
		}
	}
}
