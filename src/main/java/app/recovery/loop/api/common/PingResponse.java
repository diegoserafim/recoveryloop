package app.recovery.loop.api.common;

import java.time.Instant;

public record PingResponse(
		String status,
		String appName,
		Instant timestamp
) {
}
