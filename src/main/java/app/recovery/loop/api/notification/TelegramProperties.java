package app.recovery.loop.api.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "telegram")
public record TelegramProperties(
		String botToken,
		String defaultChatId,
		boolean enabled
) {
}
