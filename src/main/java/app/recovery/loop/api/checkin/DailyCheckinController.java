package app.recovery.loop.api.checkin;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/checkins")
class DailyCheckinController {

	private final DailyCheckinService dailyCheckinService;

	DailyCheckinController(DailyCheckinService dailyCheckinService) {
		this.dailyCheckinService = dailyCheckinService;
	}

	@PostMapping("/daily")
	@ResponseStatus(HttpStatus.CREATED)
	DailyCheckinResponse create(@Valid @RequestBody DailyCheckinRequest request) {
		return dailyCheckinService.create(request);
	}

	@GetMapping("/latest")
	ResponseEntity<DailyCheckinResponse> latest() {
		return dailyCheckinService.latest()
				.map(ResponseEntity::ok)
				.orElseGet(() -> ResponseEntity.notFound().build());
	}
}
