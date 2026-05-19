package app.recovery.loop.api.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class ApplicationConfig {

	@Bean
	Clock clock(@Value("${recoveryloop.reports.timezone:Europe/Lisbon}") String timezone) {
		return Clock.system(ZoneId.of(timezone));
	}
}
