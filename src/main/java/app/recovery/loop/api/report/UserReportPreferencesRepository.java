package app.recovery.loop.api.report;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserReportPreferencesRepository extends JpaRepository<UserReportPreferences, UUID> {
}
