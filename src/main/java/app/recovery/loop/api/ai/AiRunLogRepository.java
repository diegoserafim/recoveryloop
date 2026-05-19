package app.recovery.loop.api.ai;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AiRunLogRepository extends JpaRepository<AiRunLog, UUID> {

	List<AiRunLog> findByTenantIdAndPatientProfileId(UUID tenantId, UUID patientProfileId);
}
