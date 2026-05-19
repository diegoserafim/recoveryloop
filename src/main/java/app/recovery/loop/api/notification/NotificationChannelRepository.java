package app.recovery.loop.api.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationChannelRepository extends JpaRepository<NotificationChannel, UUID> {

	List<NotificationChannel> findByTenantIdAndPatientProfileIdAndTypeAndEnabledTrue(
			UUID tenantId,
			UUID patientProfileId,
			NotificationChannelType type);

	List<NotificationChannel> findByTenantIdAndUserAccountIdAndTypeAndEnabledTrue(
			UUID tenantId,
			UUID userAccountId,
			NotificationChannelType type);

	List<NotificationChannel> findByTenantIdAndPatientProfileIdAndType(
			UUID tenantId,
			UUID patientProfileId,
			NotificationChannelType type);

	List<NotificationChannel> findByTenantIdAndUserAccountIdAndType(
			UUID tenantId,
			UUID userAccountId,
			NotificationChannelType type);
}
