package app.recovery.loop.api.notification;

public record TelegramNotificationResult(
		TelegramNotificationStatus status,
		String message
) {

	public static TelegramNotificationResult sent() {
		return new TelegramNotificationResult(TelegramNotificationStatus.SENT, "Telegram notification sent");
	}

	public static TelegramNotificationResult disabled() {
		return new TelegramNotificationResult(TelegramNotificationStatus.DISABLED, "Telegram notifications are disabled");
	}

	public static TelegramNotificationResult skipped(String message) {
		return new TelegramNotificationResult(TelegramNotificationStatus.SKIPPED, message);
	}

	public static TelegramNotificationResult failed(String message) {
		return new TelegramNotificationResult(TelegramNotificationStatus.FAILED, message);
	}
}
