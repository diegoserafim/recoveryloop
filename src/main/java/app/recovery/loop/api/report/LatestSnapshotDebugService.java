package app.recovery.loop.api.report;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthDataBatchRepository;
import app.recovery.loop.api.ingestion.HealthRawPayloadRepository;
import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
class LatestSnapshotDebugService {

	private final HealthRawPayloadRepository rawPayloadRepository;
	private final HealthDataBatchRepository batchRepository;
	private final HealthMetricSampleRepository sampleRepository;
	private final DailyHealthSnapshotService snapshotService;
	private final UserReportPreferencesRepository preferencesRepository;
	private final ReportPromptBuilder promptBuilder;
	private final ObjectMapper objectMapper;

	LatestSnapshotDebugService(
			HealthRawPayloadRepository rawPayloadRepository,
			HealthDataBatchRepository batchRepository,
			HealthMetricSampleRepository sampleRepository,
			DailyHealthSnapshotService snapshotService,
			UserReportPreferencesRepository preferencesRepository,
			ReportPromptBuilder promptBuilder,
			ObjectMapper objectMapper) {
		this.rawPayloadRepository = rawPayloadRepository;
		this.batchRepository = batchRepository;
		this.sampleRepository = sampleRepository;
		this.snapshotService = snapshotService;
		this.preferencesRepository = preferencesRepository;
		this.promptBuilder = promptBuilder;
		this.objectMapper = objectMapper;
	}

	@Transactional(readOnly = true)
	LatestSnapshotDebugResponse latest(UUID userId) {
		HealthDataBatch batch = batchRepository.findTopByPatientProfileIdOrderByReceivedAtDesc(userId)
				.orElseThrow(() -> new IllegalArgumentException("No health batch found for userId " + userId));
		LocalDate reportDate = LocalDate.ofInstant(batch.getReceivedAt(), java.time.ZoneId.systemDefault());
		Instant start = batch.getReceivedAt().minus(7, ChronoUnit.DAYS);
		Instant end = batch.getReceivedAt().plus(1, ChronoUnit.MINUTES);
		List<HealthMetricSample> samples = sampleRepository.findByTenantIdAndPatientProfileIdAndStartTimeBetween(
				batch.getTenantId(),
				batch.getPatientProfileId(),
				start,
				end);
		DailyHealthSnapshot snapshot = snapshotService.build(reportDate, samples, java.time.ZoneId.systemDefault(), List.of(batch));
		UserReportPreferences preferences = preferencesRepository.findById(userId)
				.orElseGet(() -> UserReportPreferences.defaults(userId));
		String prompt = promptBuilder.build(snapshot, preferences);
		Object payload = rawPayloadRepository.findTopByUserIdOrderByReceivedAtDesc(userId)
				.map(raw -> parse(raw.getRawJson()))
				.orElseGet(() -> parse(batch.getPayloadJson()));
		return new LatestSnapshotDebugResponse(payload, snapshot.metricsDetected(), snapshot, preferences, prompt);
	}

	private JsonNode parse(String json) {
		try {
			return objectMapper.readTree(json);
		} catch (JacksonException ex) {
			throw new IllegalArgumentException("Invalid stored payload JSON", ex);
		}
	}
}
