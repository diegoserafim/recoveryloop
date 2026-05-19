package app.recovery.loop.api.notification;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import app.recovery.loop.api.patient.PatientProfileRepository;
import app.recovery.loop.api.report.DailyReport;

@Service
public class TelegramNotificationService {

	private static final Logger LOGGER = LoggerFactory.getLogger(TelegramNotificationService.class);
	private static final int MAX_MESSAGE_LENGTH = 4096;

	private final TelegramProperties properties;
	private final NotificationChannelRepository notificationChannelRepository;
	private final PatientProfileRepository patientProfileRepository;
	private final RestClient restClient;

	TelegramNotificationService(
			TelegramProperties properties,
			NotificationChannelRepository notificationChannelRepository,
			PatientProfileRepository patientProfileRepository) {
		this.properties = properties;
		this.notificationChannelRepository = notificationChannelRepository;
		this.patientProfileRepository = patientProfileRepository;
		this.restClient = RestClient.builder()
				.baseUrl("https://api.telegram.org")
				.build();
	}

	public TelegramNotificationResult sendDailyReport(DailyReport report) {
		if (!properties.enabled()) {
			LOGGER.info("Telegram notifications disabled. Report {} was not sent.", report.getId());
			return TelegramNotificationResult.disabled();
		}
		if (isBlank(properties.botToken())) {
			LOGGER.warn("Telegram bot token is not configured. Report {} was not sent.", report.getId());
			return TelegramNotificationResult.skipped("Telegram bot token is not configured");
		}

		Optional<String> chatId = resolveChatId(report);
		if (chatId.isEmpty()) {
			LOGGER.info("Telegram chat id not found for report. reportId={} tenantId={} patientProfileId={}",
					report.getId(), report.getTenantId(), report.getPatientProfileId());
			return TelegramNotificationResult.skipped("Telegram chat id not found for patient or user");
		}

		try {
			restClient.post()
					.uri("/bot{token}/sendMessage", properties.botToken())
					.contentType(MediaType.APPLICATION_JSON)
					.body(Map.of(
							"chat_id", chatId.get(),
							"text", formatDailyReport(report),
							"parse_mode", "Markdown"))
					.retrieve()
					.toBodilessEntity();
			LOGGER.info("Telegram daily report notification sent. reportId={} chatId={}",
					report.getId(), maskChatId(chatId.get()));
			return TelegramNotificationResult.sent();
		} catch (RuntimeException ex) {
			LOGGER.warn("Could not send Telegram daily report notification. reportId={} chatId={}",
					report.getId(), maskChatId(chatId.get()), ex);
			return TelegramNotificationResult.failed("Could not send Telegram notification");
		}
	}

	private Optional<String> resolveChatId(DailyReport report) {
		List<NotificationChannel> patientChannels = notificationChannelRepository
				.findByTenantIdAndPatientProfileIdAndTypeAndEnabledTrue(
						report.getTenantId(),
						report.getPatientProfileId(),
						NotificationChannelType.TELEGRAM);
		Optional<String> patientDestination = firstDestination(patientChannels);
		if (patientDestination.isPresent()) {
			return patientDestination;
		}

		Optional<String> userDestination = patientProfileRepository.findById(report.getPatientProfileId())
				.filter(patientProfile -> report.getTenantId().equals(patientProfile.getTenantId()))
				.map(patientProfile -> patientProfile.getUserAccountId())
				.filter(userAccountId -> userAccountId != null)
				.flatMap(userAccountId -> firstDestination(notificationChannelRepository
						.findByTenantIdAndUserAccountIdAndTypeAndEnabledTrue(
								report.getTenantId(),
								userAccountId,
								NotificationChannelType.TELEGRAM)));
		if (userDestination.isPresent()) {
			return userDestination;
		}

		if (!isBlank(properties.defaultChatId())) {
			LOGGER.info("Using fallback Telegram default chat id. reportId={}", report.getId());
			return Optional.of(properties.defaultChatId());
		}
		return Optional.empty();
	}

	private Optional<String> firstDestination(List<NotificationChannel> channels) {
		return channels.stream()
				.map(NotificationChannel::getDestination)
				.filter(destination -> !isBlank(destination))
				.findFirst();
	}

	private String formatDailyReport(DailyReport report) {
		String text = report.getAiReportText();
		if (isBlank(text)) {
			text = "Relatorio gerado sem texto de analise disponivel.";
		}

		String message = """
				*RecoveryLoop - Relatorio diario*
				Data: `%s`
				Status: `%s`

				%s
				""".formatted(report.getReportDate(), report.getStatus(), text.trim());

		if (message.length() <= MAX_MESSAGE_LENGTH) {
			return message;
		}
		return message.substring(0, MAX_MESSAGE_LENGTH - 3) + "...";
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private String maskChatId(String chatId) {
		if (chatId == null || chatId.length() <= 4) {
			return "****";
		}
		return "****" + chatId.substring(chatId.length() - 4);
	}
}
