package app.recovery.loop.api.report;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "user_report_preferences")
@Getter
@Setter
@NoArgsConstructor
public class UserReportPreferences {

	@Id
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ReportStyle reportStyle = ReportStyle.BALANCED;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ReportTone tone = ReportTone.FRIENDLY;

	@Column(nullable = false)
	private boolean includeScores = true;

	@Column(nullable = false)
	private boolean includeRawNumbers = true;

	@Column(nullable = false)
	private boolean includeRecommendations = true;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private ReportMaxLength maxLength = ReportMaxLength.MEDIUM;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant updatedAt;

	static UserReportPreferences defaults(UUID userId) {
		UserReportPreferences preferences = new UserReportPreferences();
		preferences.setUserId(userId);
		return preferences;
	}

	@PrePersist
	void prePersist() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		if (updatedAt == null) {
			updatedAt = now;
		}
	}

	@PreUpdate
	void preUpdate() {
		updatedAt = Instant.now();
	}
}
