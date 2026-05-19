package app.recovery.loop.api.patient;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PatientProfileRepository extends JpaRepository<PatientProfile, UUID> {

	List<PatientProfile> findByTenantId(UUID tenantId);

	Optional<PatientProfile> findByTenantIdAndDisplayName(UUID tenantId, String displayName);
}
