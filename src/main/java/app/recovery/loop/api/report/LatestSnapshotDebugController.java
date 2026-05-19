package app.recovery.loop.api.report;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recovery/debug")
class LatestSnapshotDebugController {

	private final LatestSnapshotDebugService service;

	LatestSnapshotDebugController(LatestSnapshotDebugService service) {
		this.service = service;
	}

	@GetMapping("/latest-snapshot/{userId}")
	LatestSnapshotDebugResponse latestSnapshot(@PathVariable UUID userId) {
		return service.latest(userId);
	}
}
