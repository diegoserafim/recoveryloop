package app.recovery.loop.api.notification;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notification-channels")
class NotificationChannelController {

	private final NotificationChannelService notificationChannelService;

	NotificationChannelController(NotificationChannelService notificationChannelService) {
		this.notificationChannelService = notificationChannelService;
	}

	@PostMapping("/telegram")
	@ResponseStatus(HttpStatus.CREATED)
	NotificationChannelResponse registerTelegram(@RequestBody TelegramChannelRequest request) {
		return notificationChannelService.registerTelegram(request);
	}
}
