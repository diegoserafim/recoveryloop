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
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "health_data_batches")
@Getter
@Setter
@NoArgsConstructor
public class HealthDataBatch {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private UUID tenantId;

	@Column(nullable = false)
	private UUID patientProfileId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private HealthDataSource source;

	@Column(length = 160)
	private String externalBatchId;

	private UUID rawPayloadId;

	@Column(nullable = false, columnDefinition = "text")
	private String payloadJson;

	@Column(nullable = false)
	private Instant receivedAt;
}
