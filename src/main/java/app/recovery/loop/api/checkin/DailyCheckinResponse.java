package app.recovery.loop.api.checkin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record DailyCheckinResponse(
		UUID id,
		UUID tenantId,
		UUID patientProfileId,
		LocalDate checkinDate,
		Integer painLevel,
		Integer fatigueLevel,
		String bowelStatus,
		Integer urineNightEvents,
		Integer paresthesiaLevel,
		String mood,
		String notes,
		Instant createdAt
) {

	static DailyCheckinResponse from(DailyCheckin checkin) {
		return new DailyCheckinResponse(
				checkin.getId(),
				checkin.getTenantId(),
				checkin.getPatientProfileId(),
				checkin.getCheckinDate(),
				checkin.getPainLevel(),
				checkin.getFatigueLevel(),
				checkin.getBowelStatus(),
				checkin.getUrineNightEvents(),
				checkin.getParesthesiaLevel(),
				checkin.getMood(),
				checkin.getNotes(),
				checkin.getCreatedAt());
	}
}
