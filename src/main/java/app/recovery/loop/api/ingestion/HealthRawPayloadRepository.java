package app.recovery.loop.api.ingestion;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface HealthRawPayloadRepository extends JpaRepository<HealthRawPayload, UUID> {

	Optional<HealthRawPayload> findTopByUserIdOrderByReceivedAtDesc(UUID userId);
}
