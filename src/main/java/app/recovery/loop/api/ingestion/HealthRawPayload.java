package app.recovery.loop.api.ingestion;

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
@Table(name = "health_raw_payload")
@Getter
@Setter
@NoArgsConstructor
public class HealthRawPayload {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private UUID userId;

	@Column(nullable = false)
	private Instant receivedAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private HealthDataSource source;

	@Column(nullable = false, columnDefinition = "text")
	private String rawJson;

	@Column(columnDefinition = "text")
	private String dateRangeDetected;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private HealthRawPayloadProcessingStatus processingStatus = HealthRawPayloadProcessingStatus.RECEIVED;

	@Column(columnDefinition = "text")
	private String errorMessage;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}
}
