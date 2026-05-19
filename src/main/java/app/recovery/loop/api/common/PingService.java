package app.recovery.loop.api.common;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
class PingService {

	private final String appName;
	private final Clock clock;

	PingService(@Value("${spring.application.name}") String appName, Clock clock) {
		this.appName = appName;
		this.clock = clock;
	}

	PingResponse ping() {
		return new PingResponse("UP", appName, Instant.now(clock));
	}
}
