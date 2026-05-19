package app.recovery.loop.api.checkin;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyCheckinRepository extends JpaRepository<DailyCheckin, UUID> {

	Optional<DailyCheckin> findByTenantIdAndPatientProfileIdAndCheckinDate(
			UUID tenantId,
			UUID patientProfileId,
			LocalDate checkinDate);

	List<DailyCheckin> findByTenantIdAndPatientProfileId(UUID tenantId, UUID patientProfileId);

	Optional<DailyCheckin> findTopByTenantIdAndPatientProfileIdOrderByCheckinDateDescCreatedAtDesc(
			UUID tenantId,
			UUID patientProfileId);
}
