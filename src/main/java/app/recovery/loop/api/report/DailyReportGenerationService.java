package app.recovery.loop.api.report;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.ai.RecoveryAiAnalysisService;
import app.recovery.loop.api.checkin.DailyCheckin;
import app.recovery.loop.api.checkin.DailyCheckinRepository;
import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthDataBatchRepository;
import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import app.recovery.loop.api.notification.TelegramNotificationService;
import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class DailyReportGenerationService {

	private static final Logger LOGGER = LoggerFactory.getLogger(DailyReportGenerationService.class);

	private final DailyReportRepository dailyReportRepository;
	private final DailyCheckinRepository dailyCheckinRepository;
	private final HealthDataBatchRepository healthDataBatchRepository;
	private final HealthMetricSampleRepository healthMetricSampleRepository;
	private final DefaultPatientContextService defaultPatientContextService;
	private final RecoveryAiAnalysisService recoveryAiAnalysisService;
	private final TelegramNotificationService telegramNotificationService;
	private final HealthDataBatchSummaryExtractor healthDataBatchSummaryExtractor;
	private final HealthMetricSampleSummaryExtractor healthMetricSampleSummaryExtractor;
	private final DailyHealthSnapshotService dailyHealthSnapshotService;
	private final UserReportPreferencesRepository userReportPreferencesRepository;
	private final ReportPromptBuilder reportPromptBuilder;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	DailyReportGenerationService(
			DailyReportRepository dailyReportRepository,
			DailyCheckinRepository dailyCheckinRepository,
			HealthDataBatchRepository healthDataBatchRepository,
			HealthMetricSampleRepository healthMetricSampleRepository,
			DefaultPatientContextService defaultPatientContextService,
			RecoveryAiAnalysisService recoveryAiAnalysisService,
			TelegramNotificationService telegramNotificationService,
			HealthDataBatchSummaryExtractor healthDataBatchSummaryExtractor,
			HealthMetricSampleSummaryExtractor healthMetricSampleSummaryExtractor,
			DailyHealthSnapshotService dailyHealthSnapshotService,
			UserReportPreferencesRepository userReportPreferencesRepository,
			ReportPromptBuilder reportPromptBuilder,
			ObjectMapper objectMapper,
			Clock clock) {
		this.dailyReportRepository = dailyReportRepository;
		this.dailyCheckinRepository = dailyCheckinRepository;
		this.healthDataBatchRepository = healthDataBatchRepository;
		this.healthMetricSampleRepository = healthMetricSampleRepository;
		this.defaultPatientContextService = defaultPatientContextService;
		this.recoveryAiAnalysisService = recoveryAiAnalysisService;
		this.telegramNotificationService = telegramNotificationService;
		this.healthDataBatchSummaryExtractor = healthDataBatchSummaryExtractor;
		this.healthMetricSampleSummaryExtractor = healthMetricSampleSummaryExtractor;
		this.dailyHealthSnapshotService = dailyHealthSnapshotService;
		this.userReportPreferencesRepository = userReportPreferencesRepository;
		this.reportPromptBuilder = reportPromptBuilder;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Transactional
	DailyReportResponse generateToday() {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		LocalDate uploadDate = LocalDate.now(clock);
		LocalDate reportDate = reportDateForUpload(Instant.now(clock));
		Instant receivedSince = reportDate.minusDays(45).atStartOfDay(clock.getZone()).toInstant();
		Instant sampleEnd = reportDate.plusDays(1).atTime(12, 0).atZone(clock.getZone()).toInstant();

		Optional<DailyCheckin> latestCheckin = dailyCheckinRepository
				.findTopByTenantIdAndPatientProfileIdOrderByCheckinDateDescCreatedAtDesc(
						context.tenant().getId(),
						context.patientProfile().getId());
		List<HealthDataBatch> recentBatches = healthDataBatchRepository
				.findByTenantIdAndPatientProfileIdAndReceivedAtGreaterThanEqual(
						context.tenant().getId(),
						context.patientProfile().getId(),
						receivedSince);
		List<HealthMetricSample> recentSamples = healthMetricSampleRepository
				.findByTenantIdAndPatientProfileIdAndStartTimeBetween(
						context.tenant().getId(),
						context.patientProfile().getId(),
						receivedSince,
						sampleEnd);

		return generateForContext(context.tenant().getId(), context.patientProfile().getId(), reportDate, uploadDate, latestCheckin, recentBatches, recentSamples);
	}

	@Transactional
	public DailyReportResponse processBatch(UUID batchId) {
		HealthDataBatch batch = healthDataBatchRepository.findById(batchId)
				.orElseThrow(() -> new IllegalArgumentException("Health data batch not found: " + batchId));
		LOGGER.info("Health data batch processing started. batchId={} tenantId={} patientProfileId={}",
				batch.getId(), batch.getTenantId(), batch.getPatientProfileId());
		long batchSampleCount = healthMetricSampleRepository.countByBatchId(batch.getId());
		if (batchSampleCount == 0) {
			throw new IllegalStateException("Cannot generate daily report because no health metric samples were extracted for batch " + batch.getId());
		}
		LocalDate uploadDate = LocalDate.ofInstant(batch.getReceivedAt(), clock.getZone());
		LocalDate reportDate = reportDateForUpload(batch.getReceivedAt());
		Instant historyStart = reportDate.minusDays(45).atStartOfDay(clock.getZone()).toInstant();
		Instant historyEnd = reportDate.plusDays(1).atTime(12, 0).atZone(clock.getZone()).toInstant();
		Optional<DailyCheckin> latestCheckin = dailyCheckinRepository
				.findTopByTenantIdAndPatientProfileIdOrderByCheckinDateDescCreatedAtDesc(
						batch.getTenantId(),
						batch.getPatientProfileId());
		List<HealthDataBatch> batchesForSummary = healthDataBatchRepository
				.findByTenantIdAndPatientProfileIdAndReceivedAtBetween(
						batch.getTenantId(),
						batch.getPatientProfileId(),
						historyStart,
						historyEnd);
		if (batchesForSummary.stream().noneMatch(existingBatch -> existingBatch.getId().equals(batch.getId()))) {
			batchesForSummary = new ArrayList<>(batchesForSummary);
			batchesForSummary.add(batch);
		}
		List<HealthMetricSample> samplesForSummary = healthMetricSampleRepository
				.findByTenantIdAndPatientProfileIdAndStartTimeBetween(
						batch.getTenantId(),
						batch.getPatientProfileId(),
						historyStart,
						historyEnd);
		return generateForContext(
				batch.getTenantId(),
				batch.getPatientProfileId(),
				reportDate,
				uploadDate,
				latestCheckin,
				batchesForSummary,
				samplesForSummary);
	}

	private DailyReportResponse generateForContext(
			UUID tenantId,
			UUID patientProfileId,
			LocalDate reportDate,
			LocalDate uploadDate,
			Optional<DailyCheckin> latestCheckin,
			List<HealthDataBatch> recentBatches,
			List<HealthMetricSample> recentSamples) {
		Map<String, Object> healthDataSummary = healthDataBatchSummaryExtractor.summarize(recentBatches, reportDate, clock.getZone());
		Map<String, Object> healthMetricSamplesSummary = healthMetricSampleSummaryExtractor.summarize(recentSamples, reportDate, clock.getZone());
		DailyHealthSnapshot snapshot = dailyHealthSnapshotService.build(reportDate, uploadDate, recentSamples, clock.getZone(), recentBatches);
		UserReportPreferences preferences = userReportPreferencesRepository.findById(patientProfileId)
				.orElseGet(() -> UserReportPreferences.defaults(patientProfileId));
		String prompt = reportPromptBuilder.build(snapshot, preferences);
		String summaryJson = buildSummaryJson(reportDate, latestCheckin, recentBatches, healthDataSummary, healthMetricSamplesSummary, snapshot, preferences, prompt);
		DailyHealthSummary healthSummary = snapshot.healthSummary();
		LOGGER.info("Daily health summary prepared before OpenClaw. reportDate={} uploadDate={} timezone={} activityWindowStart={} activityWindowEnd={} sleepWindowStart={} sleepWindowEnd={} hrvWindowStart={} hrvWindowEnd={} rawPayloadId={} rawRecords={} parsedRecords={} rawRecordCountByMetric={} filteredRecordCountByMetric={} validDaysUsedInAverages={} metricsDetected={} missingMetrics={} suspiciousMetrics={} stepsSummary={} hrvSampleCount={} summaryPayload={}",
				reportDate,
				uploadDate,
				clock.getZone(),
				healthSummary == null ? null : healthSummary.activityWindowStart(),
				healthSummary == null ? null : healthSummary.activityWindowEnd(),
				healthSummary == null ? null : healthSummary.sleepSummary().analysisWindowStart(),
				healthSummary == null ? null : healthSummary.sleepSummary().analysisWindowEnd(),
				healthSummary == null ? null : healthSummary.hrvWindowStart(),
				healthSummary == null ? null : healthSummary.hrvWindowEnd(),
				healthSummary == null ? null : healthSummary.sourcePayloadId(),
				healthSummary == null ? null : healthSummary.rawRecordCount(),
				healthSummary == null ? recentSamples.size() : healthSummary.parsedRecordCount(),
				healthSummary == null ? null : healthSummary.rawRecordCountByMetric(),
				healthSummary == null ? null : healthSummary.filteredRecordCountByMetric(),
				healthSummary == null ? null : healthSummary.validDaysUsedInAverages(),
				healthSummary == null ? null : healthSummary.metricsDetected(),
				healthSummary == null ? null : healthSummary.missingMetrics(),
				healthSummary == null ? null : healthSummary.suspiciousMetrics(),
				healthSummary == null ? null : healthSummary.stepsSummary(),
				healthSummary == null ? null : healthSummary.hrvSummary().sampleCount(),
				healthSummary);
		LOGGER.info("Consolidated normalized health snapshot sent to OpenClaw. tenantId={} patientProfileId={} reportDate={} style={} promptLength={} summaryJson={}",
				tenantId, patientProfileId, reportDate, preferences.getReportStyle(), prompt.length(), summaryJson);

		DailyReport report = dailyReportRepository
				.findByTenantIdAndPatientProfileIdAndReportDate(
						tenantId,
						patientProfileId,
						reportDate)
				.orElseGet(DailyReport::new);
		report.setTenantId(tenantId);
		report.setPatientProfileId(patientProfileId);
		report.setReportDate(reportDate);
		report.setSummaryJson(summaryJson);
		report.setAiReportText(null);
		report.setStatus(DailyReportStatus.GENERATING);

		DailyReport savedReport = dailyReportRepository.save(report);
		LOGGER.info("Daily report saved. reportId={} tenantId={} patientProfileId={} reportDate={} batchCount={}",
				savedReport.getId(), tenantId, patientProfileId, reportDate, recentBatches.size());
		DailyReport analyzedReport = recoveryAiAnalysisService.analyzeAndStore(savedReport);
		var telegramResult = telegramNotificationService.sendDailyReport(analyzedReport);
		if (telegramResult.status() == app.recovery.loop.api.notification.TelegramNotificationStatus.SENT
				&& analyzedReport.getStatus() == DailyReportStatus.READY) {
			analyzedReport.setStatus(DailyReportStatus.SENT);
			analyzedReport = dailyReportRepository.save(analyzedReport);
		}
		LOGGER.info("Daily report processing finished. reportId={} status={} telegramStatus={}",
				analyzedReport.getId(), analyzedReport.getStatus(), telegramResult.status());
		return DailyReportResponse.from(analyzedReport);
	}

	@Transactional(readOnly = true)
	Optional<DailyReportResponse> latest() {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		return dailyReportRepository
				.findTopByTenantIdAndPatientProfileIdOrderByReportDateDescCreatedAtDesc(
						context.tenant().getId(),
						context.patientProfile().getId())
				.map(DailyReportResponse::from);
	}

	private LocalDate reportDateForUpload(Instant uploadedAt) {
		return LocalDate.ofInstant(uploadedAt, clock.getZone()).minusDays(1);
	}

	private String buildSummaryJson(
			LocalDate reportDate,
			Optional<DailyCheckin> latestCheckin,
			List<HealthDataBatch> batches,
			Map<String, Object> healthDataSummary,
			Map<String, Object> healthMetricSamplesSummary,
			DailyHealthSnapshot snapshot,
			UserReportPreferences preferences,
			String prompt) {
		Map<String, Object> summary = new LinkedHashMap<>();
		summary.put("data", reportDate);
		summary.put("janelaComparacaoDias", 7);
		summary.put("batchesUsadosNoResumo", batches.size());
		summary.put("healthDataResumo", healthDataSummary);
		summary.put("healthMetricSamplesResumo", healthMetricSamplesSummary);
		summary.put("snapshotNormalizado", snapshot);
		summary.put("dailyHealthSummary", snapshot.healthSummary());
		summary.put("preferenciasUsuario", preferences);
		summary.put("promptFinal", prompt);
		summary.put("ultimoCheckin", latestCheckin.map(this::checkinSummary).orElse(null));
		summary.put("observacoesPrincipais", buildObservations(latestCheckin, batches.size(), healthDataSummary, healthMetricSamplesSummary));
		try {
			return objectMapper.writeValueAsString(summary);
		} catch (JacksonException ex) {
			throw new IllegalStateException("Could not serialize daily report summary", ex);
		}
	}

	private Map<String, Object> checkinSummary(DailyCheckin checkin) {
		Map<String, Object> summary = new LinkedHashMap<>();
		summary.put("checkinDate", checkin.getCheckinDate());
		summary.put("painLevel", checkin.getPainLevel());
		summary.put("fatigueLevel", checkin.getFatigueLevel());
		summary.put("bowelStatus", checkin.getBowelStatus());
		summary.put("urineNightEvents", checkin.getUrineNightEvents());
		summary.put("paresthesiaLevel", checkin.getParesthesiaLevel());
		summary.put("mood", checkin.getMood());
		summary.put("notes", checkin.getNotes());
		return summary;
	}

	private List<String> buildObservations(
			Optional<DailyCheckin> latestCheckin,
			int batchCount,
			Map<String, Object> healthDataSummary,
			Map<String, Object> healthMetricSamplesSummary) {
		List<String> observations = new ArrayList<>();
		observations.add(batchCount + " lote(s) de dados de saude usados na janela de ate 7 dias.");
		observations.addAll(healthDataBatchSummaryExtractor.observations(healthDataSummary));
		Object totalSamples = healthMetricSamplesSummary.get("totalSamples");
		if (totalSamples instanceof Integer count && count > 0) {
			observations.add(count + " amostra(s) normalizadas em health_metric_samples usadas no resumo.");
		}
		if (latestCheckin.isEmpty()) {
			observations.add("Nenhum check-in manual encontrado para o paciente default.");
			return observations;
		}

		DailyCheckin checkin = latestCheckin.get();
		observations.add("Ultimo check-in registrado em " + checkin.getCheckinDate() + ".");
		if (checkin.getPainLevel() != null && checkin.getPainLevel() >= 7) {
			observations.add("Nivel de dor elevado informado no ultimo check-in.");
		}
		if (checkin.getFatigueLevel() != null && checkin.getFatigueLevel() >= 7) {
			observations.add("Nivel de fadiga elevado informado no ultimo check-in.");
		}
		if (checkin.getParesthesiaLevel() != null && checkin.getParesthesiaLevel() >= 7) {
			observations.add("Parestesia elevada informada no ultimo check-in.");
		}
		if (checkin.getNotes() != null && !checkin.getNotes().isBlank()) {
			observations.add("Notas do paciente: " + checkin.getNotes());
		}
		return observations;
	}

}
