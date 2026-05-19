package app.recovery.loop.api.ingestion;

import java.time.Instant;
import java.util.UUID;

public record HealthAutoExportIngestResponse(
		UUID batchId,
		Instant receivedAt,
		String status
) {
}
