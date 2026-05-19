package app.recovery.loop.api.ingestion;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/ingest")
class HealthAutoExportIngestController {

	private final HealthAutoExportIngestionService ingestionService;

	HealthAutoExportIngestController(HealthAutoExportIngestionService ingestionService) {
		this.ingestionService = ingestionService;
	}

	@PostMapping("/health-auto-export")
	@ResponseStatus(HttpStatus.CREATED)
	HealthAutoExportIngestResponse ingest(@RequestBody JsonNode payload) {
		return ingestionService.ingest(payload);
	}
}
