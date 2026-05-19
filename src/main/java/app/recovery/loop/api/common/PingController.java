package app.recovery.loop.api.common;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class PingController {

	private final PingService pingService;

	PingController(PingService pingService) {
		this.pingService = pingService;
	}

	@GetMapping("/ping")
	PingResponse ping() {
		return pingService.ping();
	}
}
