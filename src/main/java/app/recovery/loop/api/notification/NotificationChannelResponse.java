package app.recovery.loop.api.notification;

import java.time.Instant;
import java.util.UUID;

public record NotificationChannelResponse(
		UUID id,
		UUID tenantId,
		UUID patientProfileId,
		UUID userId,
		NotificationChannelType type,
		String destination,
		boolean enabled,
		Instant createdAt,
		Instant updatedAt
) {

	static NotificationChannelResponse from(NotificationChannel channel) {
		return new NotificationChannelResponse(
				channel.getId(),
				channel.getTenantId(),
				channel.getPatientProfileId(),
				channel.getUserAccountId(),
				channel.getType(),
				channel.getDestination(),
				channel.isEnabled(),
				channel.getCreatedAt(),
				channel.getUpdatedAt());
	}
}
