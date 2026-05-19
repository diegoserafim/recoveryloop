package app.recovery.loop.api.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.recovery.loop.api.ai.RecoveryAiAnalysisService;
import app.recovery.loop.api.checkin.DailyCheckinRepository;
import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthDataBatchRepository;
import app.recovery.loop.api.ingestion.HealthDataSource;
import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import app.recovery.loop.api.notification.TelegramNotificationResult;
import app.recovery.loop.api.notification.TelegramNotificationService;
import app.recovery.loop.api.tenant.DefaultPatientContextService;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class DailyReportGenerationServiceTest {

	private static final Instant RECEIVED_AT = Instant.parse("2026-05-08T22:15:00Z");

	@Mock
	private DailyReportRepository dailyReportRepository;

	@Mock
	private DailyCheckinRepository dailyCheckinRepository;

	@Mock
	private HealthDataBatchRepository healthDataBatchRepository;

	@Mock
	private HealthMetricSampleRepository healthMetricSampleRepository;

	@Mock
	private DefaultPatientContextService defaultPatientContextService;

	@Mock
	private RecoveryAiAnalysisService recoveryAiAnalysisService;

	@Mock
	private TelegramNotificationService telegramNotificationService;

	@Mock
	private UserReportPreferencesRepository userReportPreferencesRepository;

	private final ObjectMapper objectMapper = new ObjectMapper();

	private DailyReportGenerationService generationService;

	@BeforeEach
	void setUp() {
		generationService = new DailyReportGenerationService(
				dailyReportRepository,
				dailyCheckinRepository,
				healthDataBatchRepository,
				healthMetricSampleRepository,
				defaultPatientContextService,
				recoveryAiAnalysisService,
				telegramNotificationService,
				new HealthDataBatchSummaryExtractor(objectMapper),
				new HealthMetricSampleSummaryExtractor(),
				new DailyHealthSnapshotService(),
				userReportPreferencesRepository,
				new ReportPromptBuilder(),
				objectMapper,
				Clock.fixed(RECEIVED_AT, ZoneId.of("Europe/Lisbon")));
	}

	@Test
	void processBatchCreatesReportAnalyzesAndSendsTelegram() {
		UUID batchId = UUID.randomUUID();
		UUID reportId = UUID.randomUUID();
		UUID tenantId = UUID.randomUUID();
		UUID patientProfileId = UUID.randomUUID();
		HealthDataBatch batch = batch(batchId, tenantId, patientProfileId);
		HealthMetricSample sample = sample(batchId, tenantId, patientProfileId);

		when(healthDataBatchRepository.findById(batchId)).thenReturn(Optional.of(batch));
		when(healthMetricSampleRepository.countByBatchId(batchId)).thenReturn(1L);
		when(dailyCheckinRepository.findTopByTenantIdAndPatientProfileIdOrderByCheckinDateDescCreatedAtDesc(
				tenantId, patientProfileId)).thenReturn(Optional.empty());
		when(healthDataBatchRepository.findByTenantIdAndPatientProfileIdAndReceivedAtBetween(
				eq(tenantId), eq(patientProfileId), any(Instant.class), any(Instant.class)))
				.thenReturn(java.util.List.of(batch));
		when(healthMetricSampleRepository.findByTenantIdAndPatientProfileIdAndStartTimeBetween(
				eq(tenantId), eq(patientProfileId), any(Instant.class), any(Instant.class)))
				.thenReturn(java.util.List.of(sample));
		when(dailyReportRepository.findByTenantIdAndPatientProfileIdAndReportDate(
				tenantId, patientProfileId, RECEIVED_AT.atZone(ZoneId.of("Europe/Lisbon")).toLocalDate().minusDays(1)))
				.thenReturn(Optional.empty());
		when(userReportPreferencesRepository.findById(patientProfileId)).thenReturn(Optional.empty());
		when(dailyReportRepository.save(any(DailyReport.class))).thenAnswer(invocation -> {
			DailyReport report = invocation.getArgument(0);
			if (report.getId() == null) {
				report.setId(reportId);
			}
			return report;
		});
		when(recoveryAiAnalysisService.analyzeAndStore(any(DailyReport.class))).thenAnswer(invocation -> {
			DailyReport report = invocation.getArgument(0);
			report.setAiReportText("Relatorio gerado pela IA");
			report.setStatus(DailyReportStatus.READY);
			return report;
		});
		when(telegramNotificationService.sendDailyReport(any(DailyReport.class)))
				.thenReturn(TelegramNotificationResult.sent());

		DailyReportResponse response = generationService.processBatch(batchId);

		ArgumentCaptor<DailyReport> reportCaptor = ArgumentCaptor.forClass(DailyReport.class);
		verify(recoveryAiAnalysisService).analyzeAndStore(reportCaptor.capture());
		DailyReport reportSentToAi = reportCaptor.getValue();

		assertThat(response.id()).isEqualTo(reportId);
		assertThat(response.status()).isEqualTo(DailyReportStatus.SENT);
		assertThat(reportSentToAi.getTenantId()).isEqualTo(tenantId);
		assertThat(reportSentToAi.getPatientProfileId()).isEqualTo(patientProfileId);
		assertThat(reportSentToAi.getReportDate()).isEqualTo(RECEIVED_AT.atZone(ZoneId.of("Europe/Lisbon")).toLocalDate().minusDays(1));
		assertThat(reportSentToAi.getSummaryJson()).contains("batchesUsadosNoResumo", "HKQuantityTypeIdentifierHeartRate", "healthMetricSamplesResumo", "snapshotNormalizado", "promptFinal", "Data analisada");
		verify(telegramNotificationService).sendDailyReport(any(DailyReport.class));
	}

	private HealthDataBatch batch(UUID batchId, UUID tenantId, UUID patientProfileId) {
		HealthDataBatch batch = new HealthDataBatch();
		batch.setId(batchId);
		batch.setTenantId(tenantId);
		batch.setPatientProfileId(patientProfileId);
		batch.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		batch.setReceivedAt(RECEIVED_AT);
		batch.setPayloadJson("""
				{"data":[{"type":"HKQuantityTypeIdentifierHeartRate","value":72,"unit":"count/min","start":"2026-05-08T22:10:00Z"}]}
				""");
		return batch;
	}

	private HealthMetricSample sample(UUID batchId, UUID tenantId, UUID patientProfileId) {
		HealthMetricSample sample = new HealthMetricSample();
		sample.setBatchId(batchId);
		sample.setTenantId(tenantId);
		sample.setPatientProfileId(patientProfileId);
		sample.setMetricType("heart_rate");
		sample.setValueNumeric(java.math.BigDecimal.valueOf(72));
		sample.setUnit("count/min");
		sample.setStartTime(RECEIVED_AT.minusSeconds(60));
		sample.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		return sample;
	}
}
