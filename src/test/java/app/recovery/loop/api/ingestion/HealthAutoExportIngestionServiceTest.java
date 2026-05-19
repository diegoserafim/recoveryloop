package app.recovery.loop.api.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.recovery.loop.api.ai.RecoveryAiAnalysisService;
import app.recovery.loop.api.patient.PatientProfile;
import app.recovery.loop.api.report.DailyReportGenerationService;
import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;
import app.recovery.loop.api.tenant.Tenant;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class HealthAutoExportIngestionServiceTest {

	private static final Instant NOW = Instant.parse("2026-05-08T12:00:00Z");

	@Mock
	private HealthDataBatchRepository batchRepository;

	@Mock
	private HealthRawPayloadRepository rawPayloadRepository;

	@Mock
	private DefaultPatientContextService defaultPatientContextService;

	@Mock
	private HealthMetricSampleExtractionService healthMetricSampleExtractionService;

	@Mock
	private DailyReportGenerationService dailyReportGenerationService;

	@Mock
	private RecoveryAiAnalysisService recoveryAiAnalysisService;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

	private HealthAutoExportIngestionService ingestionService;

	@BeforeEach
	void setUp() {
		ingestionService = new HealthAutoExportIngestionService(
				batchRepository,
				rawPayloadRepository,
				defaultPatientContextService,
				healthMetricSampleExtractionService,
				dailyReportGenerationService,
				recoveryAiAnalysisService,
				objectMapper,
				clock);
	}

	@Test
	void ingestStoresRawPayloadForDefaultContext() throws Exception {
		UUID tenantId = UUID.randomUUID();
		UUID patientId = UUID.randomUUID();
		UUID batchId = UUID.randomUUID();

		Tenant tenant = new Tenant();
		tenant.setId(tenantId);
		PatientProfile patientProfile = new PatientProfile();
		patientProfile.setId(patientId);
		patientProfile.setTenantId(tenantId);

		when(defaultPatientContextService.resolve()).thenReturn(new DefaultPatientContext(tenant, patientProfile));
		when(batchRepository.save(any(HealthDataBatch.class))).thenAnswer(invocation -> {
			HealthDataBatch batch = invocation.getArgument(0);
			batch.setId(batchId);
			return batch;
		});
		when(rawPayloadRepository.save(any(HealthRawPayload.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(healthMetricSampleExtractionService.extractAndSave(any(HealthDataBatch.class)))
				.thenReturn(new HealthMetricSampleExtractionService.ExtractionResult(
						batchId,
						java.util.Set.of("data"),
						java.util.Set.of("heart_rate"),
						java.util.Map.of("heart_rate", 1L),
						java.util.Set.of(),
						java.util.List.of(new app.recovery.loop.api.metrics.HealthMetricSample()),
						1,
						1));

		HealthAutoExportIngestResponse response = ingestionService.ingest(
				objectMapper.readTree("{\"workouts\":[{\"type\":\"walk\"}],\"heart_rate\":72}"));

		ArgumentCaptor<HealthDataBatch> batchCaptor = ArgumentCaptor.forClass(HealthDataBatch.class);
		verify(batchRepository).save(batchCaptor.capture());
		verify(rawPayloadRepository, org.mockito.Mockito.atLeastOnce()).save(any(HealthRawPayload.class));
		HealthDataBatch savedBatch = batchCaptor.getValue();

		assertThat(response.batchId()).isEqualTo(batchId);
		assertThat(response.receivedAt()).isEqualTo(NOW);
		assertThat(response.status()).isEqualTo("STORED");
		assertThat(savedBatch.getTenantId()).isEqualTo(tenantId);
		assertThat(savedBatch.getPatientProfileId()).isEqualTo(patientId);
		assertThat(savedBatch.getSource()).isEqualTo(HealthDataSource.HEALTH_AUTO_EXPORT);
		assertThat(savedBatch.getReceivedAt()).isEqualTo(NOW);
		assertThat(objectMapper.readTree(savedBatch.getPayloadJson()).get("heart_rate").intValue()).isEqualTo(72);
		verify(dailyReportGenerationService).processBatch(batchId);
	}

	@Test
	void ingestReturnsStoredAndRecordsFailureWhenAutomaticProcessingFails() throws Exception {
		UUID tenantId = UUID.randomUUID();
		UUID patientId = UUID.randomUUID();
		UUID batchId = UUID.randomUUID();

		Tenant tenant = new Tenant();
		tenant.setId(tenantId);
		PatientProfile patientProfile = new PatientProfile();
		patientProfile.setId(patientId);
		patientProfile.setTenantId(tenantId);

		when(defaultPatientContextService.resolve()).thenReturn(new DefaultPatientContext(tenant, patientProfile));
		when(batchRepository.save(any(HealthDataBatch.class))).thenAnswer(invocation -> {
			HealthDataBatch batch = invocation.getArgument(0);
			batch.setId(batchId);
			return batch;
		});
		when(rawPayloadRepository.save(any(HealthRawPayload.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(healthMetricSampleExtractionService.extractAndSave(any(HealthDataBatch.class)))
				.thenReturn(new HealthMetricSampleExtractionService.ExtractionResult(
						batchId,
						java.util.Set.of("data"),
						java.util.Set.of("heart_rate"),
						java.util.Map.of("heart_rate", 1L),
						java.util.Set.of(),
						java.util.List.of(new app.recovery.loop.api.metrics.HealthMetricSample()),
						1,
						1));
		RuntimeException failure = new IllegalStateException("processing failed");
		doThrow(failure).when(dailyReportGenerationService).processBatch(batchId);

		HealthAutoExportIngestResponse response = ingestionService.ingest(
				objectMapper.readTree("{\"workouts\":[{\"type\":\"walk\"}],\"heart_rate\":72}"));

		assertThat(response.batchId()).isEqualTo(batchId);
		assertThat(response.status()).isEqualTo("STORED");
		verify(recoveryAiAnalysisService).recordBatchProcessingFailure(any(HealthDataBatch.class), any(RuntimeException.class));
	}

	@Test
	void ingestDoesNotGenerateReportWhenNoSamplesWereExtracted() throws Exception {
		UUID tenantId = UUID.randomUUID();
		UUID patientId = UUID.randomUUID();
		UUID batchId = UUID.randomUUID();

		Tenant tenant = new Tenant();
		tenant.setId(tenantId);
		PatientProfile patientProfile = new PatientProfile();
		patientProfile.setId(patientId);
		patientProfile.setTenantId(tenantId);

		when(defaultPatientContextService.resolve()).thenReturn(new DefaultPatientContext(tenant, patientProfile));
		when(batchRepository.save(any(HealthDataBatch.class))).thenAnswer(invocation -> {
			HealthDataBatch batch = invocation.getArgument(0);
			batch.setId(batchId);
			return batch;
		});
		when(rawPayloadRepository.save(any(HealthRawPayload.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(healthMetricSampleExtractionService.extractAndSave(any(HealthDataBatch.class)))
				.thenReturn(new HealthMetricSampleExtractionService.ExtractionResult(
						batchId,
						java.util.Set.of("unexpected"),
						java.util.Set.of(),
						java.util.Map.of(),
						java.util.Set.of(),
						java.util.List.of(),
						0,
						0));

		HealthAutoExportIngestResponse response = ingestionService.ingest(
				objectMapper.readTree("{\"unexpected\":true}"));

		assertThat(response.status()).isEqualTo("STORED_WITH_WARNING_NO_SAMPLES");
		verify(recoveryAiAnalysisService).recordBatchProcessingFailure(any(HealthDataBatch.class), any(RuntimeException.class));
		org.mockito.Mockito.verifyNoInteractions(dailyReportGenerationService);
	}
}
