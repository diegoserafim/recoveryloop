package app.recovery.loop.api.notification;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import app.recovery.loop.api.report.DailyReportRepository;
import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;

@RestController
@RequestMapping("/api/v1/notifications")
class TelegramNotificationController {

	private final TelegramNotificationService telegramNotificationService;
	private final DailyReportRepository dailyReportRepository;
	private final DefaultPatientContextService defaultPatientContextService;

	TelegramNotificationController(
			TelegramNotificationService telegramNotificationService,
			DailyReportRepository dailyReportRepository,
			DefaultPatientContextService defaultPatientContextService) {
		this.telegramNotificationService = telegramNotificationService;
		this.dailyReportRepository = dailyReportRepository;
		this.defaultPatientContextService = defaultPatientContextService;
	}

	@PostMapping("/test/telegram")
	ResponseEntity<TelegramNotificationResult> testTelegram() {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		return dailyReportRepository
				.findTopByTenantIdAndPatientProfileIdOrderByReportDateDescCreatedAtDesc(
						context.tenant().getId(),
						context.patientProfile().getId())
				.map(telegramNotificationService::sendDailyReport)
				.map(ResponseEntity::ok)
				.orElseGet(() -> ResponseEntity.notFound().build());
	}
}
