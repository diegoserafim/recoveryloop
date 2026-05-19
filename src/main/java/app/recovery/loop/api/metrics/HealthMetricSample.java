package app.recovery.loop.api.metrics;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import app.recovery.loop.api.ingestion.HealthDataSource;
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
@Table(name = "health_metric_samples")
@Getter
@Setter
@NoArgsConstructor
public class HealthMetricSample {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private UUID tenantId;

	@Column(nullable = false)
	private UUID patientProfileId;

	@Column(nullable = false)
	private UUID batchId;

	@Column(nullable = false, length = 80)
	private String metricType;

	@Column(nullable = false, length = 64)
	private String sampleHash;

	@Column(precision = 18, scale = 6)
	private BigDecimal valueNumeric;

	@Column(columnDefinition = "text")
	private String valueText;

	@Column(length = 40)
	private String unit;

	@Column(nullable = false)
	private Instant startTime;

	private Instant endTime;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private HealthDataSource source;

	@Column(columnDefinition = "text")
	private String rawMetadataJson;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}
}
