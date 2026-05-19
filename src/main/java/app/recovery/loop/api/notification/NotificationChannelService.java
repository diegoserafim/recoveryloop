package app.recovery.loop.api.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;

@Service
class NotificationChannelService {

	private final NotificationChannelRepository notificationChannelRepository;
	private final DefaultPatientContextService defaultPatientContextService;

	NotificationChannelService(
			NotificationChannelRepository notificationChannelRepository,
			DefaultPatientContextService defaultPatientContextService) {
		this.notificationChannelRepository = notificationChannelRepository;
		this.defaultPatientContextService = defaultPatientContextService;
	}

	@Transactional
	NotificationChannelResponse registerTelegram(TelegramChannelRequest request) {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		UUID patientProfileId = request.patientProfileId();
		UUID userId = request.userId();
		if (patientProfileId == null && userId == null) {
			patientProfileId = context.patientProfile().getId();
			userId = context.patientProfile().getUserAccountId();
		}
		if (isBlank(request.chatId())) {
			throw new IllegalArgumentException("chatId is required");
		}

		List<NotificationChannel> existing = patientProfileId != null
				? notificationChannelRepository.findByTenantIdAndPatientProfileIdAndType(
						context.tenant().getId(), patientProfileId, NotificationChannelType.TELEGRAM)
				: notificationChannelRepository.findByTenantIdAndUserAccountIdAndType(
						context.tenant().getId(), userId, NotificationChannelType.TELEGRAM);

		NotificationChannel channel = existing.stream().findFirst().orElseGet(NotificationChannel::new);
		channel.setTenantId(context.tenant().getId());
		channel.setPatientProfileId(patientProfileId);
		channel.setUserAccountId(userId);
		channel.setType(NotificationChannelType.TELEGRAM);
		channel.setDestination(request.chatId().trim());
		channel.setEnabled(request.enabled() == null || request.enabled());
		return NotificationChannelResponse.from(notificationChannelRepository.save(channel));
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
