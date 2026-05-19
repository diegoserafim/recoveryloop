package app.recovery.loop.api.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DailyReportResponse(
		UUID id,
		UUID tenantId,
		UUID patientProfileId,
		LocalDate reportDate,
		String summaryJson,
		String aiReportText,
		DailyReportStatus status,
		Instant createdAt
) {

	static DailyReportResponse from(DailyReport report) {
		return new DailyReportResponse(
				report.getId(),
				report.getTenantId(),
				report.getPatientProfileId(),
				report.getReportDate(),
				report.getSummaryJson(),
				report.getAiReportText(),
				report.getStatus(),
				report.getCreatedAt());
	}
}
