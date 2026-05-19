package app.recovery.loop.api.notification;

import java.util.UUID;

public record TelegramChannelRequest(
		UUID patientProfileId,
		UUID userId,
		String chatId,
		Boolean enabled
) {
}
