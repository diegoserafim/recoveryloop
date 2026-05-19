package app.recovery.loop.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "recoveryloop")
public record SecurityProperties(Ingestion ingestion) {

	public record Ingestion(String apiKey) {
	}
}
