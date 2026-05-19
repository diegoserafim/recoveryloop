package app.recovery.loop.api.report;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyReportRepository extends JpaRepository<DailyReport, UUID> {

	Optional<DailyReport> findByTenantIdAndPatientProfileIdAndReportDate(
			UUID tenantId,
			UUID patientProfileId,
			LocalDate reportDate);

	Optional<DailyReport> findTopByTenantIdAndPatientProfileIdOrderByReportDateDescCreatedAtDesc(
			UUID tenantId,
			UUID patientProfileId);
}
