package app.recovery.loop.api.ingestion;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HealthDataBatchRepository extends JpaRepository<HealthDataBatch, UUID> {

	List<HealthDataBatch> findByTenantIdAndPatientProfileId(UUID tenantId, UUID patientProfileId);

	List<HealthDataBatch> findByTenantIdAndPatientProfileIdAndReceivedAtGreaterThanEqual(
			UUID tenantId,
			UUID patientProfileId,
			Instant receivedAt);

	List<HealthDataBatch> findByTenantIdAndPatientProfileIdAndReceivedAtBetween(
			UUID tenantId,
			UUID patientProfileId,
			Instant start,
			Instant end);

	Optional<HealthDataBatch> findByTenantIdAndExternalBatchId(UUID tenantId, String externalBatchId);

	Optional<HealthDataBatch> findTopByPatientProfileIdOrderByReceivedAtDesc(UUID patientProfileId);
}
