package app.recovery.loop.api.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "openclaw")
public record OpenClawProperties(
		String baseUrl,
		String apiKey,
		Integer timeoutMs
) {

	int resolvedTimeoutMs() {
		return timeoutMs == null || timeoutMs <= 0 ? 30000 : timeoutMs;
	}
}
