package app.recovery.loop.api.checkin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "daily_checkins")
@Getter
@Setter
@NoArgsConstructor
public class DailyCheckin {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private UUID tenantId;

	@Column(nullable = false)
	private UUID patientProfileId;

	@Column(nullable = false)
	private LocalDate checkinDate;

	@Column(nullable = false)
	private Integer painLevel;

	@Column(nullable = false)
	private Integer fatigueLevel;

	@Column(length = 80)
	private String bowelStatus;

	private Integer urineNightEvents;

	@Column(nullable = false)
	private Integer paresthesiaLevel;

	@Column(length = 80)
	private String mood;

	@Column(columnDefinition = "text")
	private String notes;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}
}
