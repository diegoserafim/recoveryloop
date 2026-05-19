package app.recovery.loop.api.ai;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ai_run_logs")
@Getter
@Setter
@NoArgsConstructor
public class AiRunLog {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private UUID tenantId;

	@Column(nullable = false)
	private UUID patientProfileId;

	@Column(nullable = false, length = 80)
	private String provider;

	@Column(nullable = false, length = 120)
	private String model;

	@Column(columnDefinition = "text")
	private String requestSummaryJson;

	@Column(columnDefinition = "text")
	private String requestPrompt;

	@Column(columnDefinition = "text")
	private String responseText;

	@Column(columnDefinition = "text")
	private String errorMessage;

	private Integer inputTokens;

	private Integer outputTokens;

	@Column(precision = 12, scale = 6)
	private BigDecimal costEstimate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private AiRunStatus status;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant startedAt;

	private Instant completedAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
		if (startedAt == null) {
			startedAt = createdAt;
		}
	}
}
