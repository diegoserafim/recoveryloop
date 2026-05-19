package app.recovery.loop.api.report;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ReportPromptTemplateRepository extends JpaRepository<ReportPromptTemplate, UUID> {

	Optional<ReportPromptTemplate> findByTemplateKeyAndEnabledTrue(String templateKey);
}
