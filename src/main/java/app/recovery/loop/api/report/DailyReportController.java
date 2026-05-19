package app.recovery.loop.api.report;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
class DailyReportController {

	private final DailyReportGenerationService dailyReportGenerationService;

	DailyReportController(DailyReportGenerationService dailyReportGenerationService) {
		this.dailyReportGenerationService = dailyReportGenerationService;
	}

	@PostMapping("/generate/today")
	@ResponseStatus(HttpStatus.CREATED)
	DailyReportResponse generateToday() {
		return dailyReportGenerationService.generateToday();
	}

	@PostMapping("/process-batch/{batchId}")
	@ResponseStatus(HttpStatus.CREATED)
	DailyReportResponse processBatch(@PathVariable UUID batchId) {
		return dailyReportGenerationService.processBatch(batchId);
	}

	@GetMapping("/latest")
	ResponseEntity<DailyReportResponse> latest() {
		return dailyReportGenerationService.latest()
				.map(ResponseEntity::ok)
				.orElseGet(() -> ResponseEntity.notFound().build());
	}
}
