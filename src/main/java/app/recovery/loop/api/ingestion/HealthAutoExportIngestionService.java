package app.recovery.loop.api.ingestion;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import app.recovery.loop.api.ai.RecoveryAiAnalysisService;
import app.recovery.loop.api.report.DailyReportGenerationService;
import app.recovery.loop.api.tenant.DefaultPatientContext;
import app.recovery.loop.api.tenant.DefaultPatientContextService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class HealthAutoExportIngestionService {

	private static final Logger LOGGER = LoggerFactory.getLogger(HealthAutoExportIngestionService.class);

	private final HealthDataBatchRepository batchRepository;
	private final HealthRawPayloadRepository rawPayloadRepository;
	private final DefaultPatientContextService defaultPatientContextService;
	private final HealthMetricSampleExtractionService healthMetricSampleExtractionService;
	private final DailyReportGenerationService dailyReportGenerationService;
	private final RecoveryAiAnalysisService recoveryAiAnalysisService;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	HealthAutoExportIngestionService(
			HealthDataBatchRepository batchRepository,
			HealthRawPayloadRepository rawPayloadRepository,
			DefaultPatientContextService defaultPatientContextService,
			HealthMetricSampleExtractionService healthMetricSampleExtractionService,
			DailyReportGenerationService dailyReportGenerationService,
			RecoveryAiAnalysisService recoveryAiAnalysisService,
			ObjectMapper objectMapper,
			Clock clock) {
		this.batchRepository = batchRepository;
		this.rawPayloadRepository = rawPayloadRepository;
		this.defaultPatientContextService = defaultPatientContextService;
		this.healthMetricSampleExtractionService = healthMetricSampleExtractionService;
		this.dailyReportGenerationService = dailyReportGenerationService;
		this.recoveryAiAnalysisService = recoveryAiAnalysisService;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	HealthAutoExportIngestResponse ingest(JsonNode payload) {
		DefaultPatientContext context = defaultPatientContextService.resolve();
		Instant receivedAt = Instant.now(clock);
		LOGGER.info("Health Auto Export batch received. tenantId={} patientProfileId={} receivedAt={}",
				context.tenant().getId(), context.patientProfile().getId(), receivedAt);
		String rawJson = toRawJson(payload);
		HealthRawPayload rawPayload = new HealthRawPayload();
		rawPayload.setUserId(context.patientProfile().getId());
		rawPayload.setReceivedAt(receivedAt);
		rawPayload.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		rawPayload.setRawJson(rawJson);
		rawPayload.setDateRangeDetected(detectDateRange(payload));
		rawPayload.setProcessingStatus(HealthRawPayloadProcessingStatus.RECEIVED);
		HealthRawPayload savedRawPayload = rawPayloadRepository.save(rawPayload);
		LOGGER.info("Health Auto Export raw payload saved before parsing. rawPayloadId={} userId={} receivedAt={}",
				savedRawPayload.getId(), savedRawPayload.getUserId(), savedRawPayload.getReceivedAt());

		HealthDataBatch batch = new HealthDataBatch();
		batch.setTenantId(context.tenant().getId());
		batch.setPatientProfileId(context.patientProfile().getId());
		batch.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		batch.setPayloadJson(rawJson);
		batch.setReceivedAt(receivedAt);
		batch.setRawPayloadId(savedRawPayload.getId());

		HealthDataBatch savedBatch = batchRepository.save(batch);
		LOGGER.info("Health Auto Export batch saved. batchId={} tenantId={} patientProfileId={}",
				savedBatch.getId(), savedBatch.getTenantId(), savedBatch.getPatientProfileId());

		try {
			HealthMetricSampleExtractionService.ExtractionResult extraction = healthMetricSampleExtractionService.extractAndSave(savedBatch);
			if (extraction.savedCount() == 0) {
				IllegalStateException failure = new IllegalStateException("No health metric samples extracted from Health Auto Export batch " + savedBatch.getId());
				LOGGER.warn("Health Auto Export batch processing skipped because no samples were extracted. batchId={} topLevelKeys={} metricTypesDetected={}",
						savedBatch.getId(), extraction.topLevelKeys(), extraction.metricTypesDetected());
				savedRawPayload.setProcessingStatus(HealthRawPayloadProcessingStatus.WARNING_NO_SAMPLES);
				savedRawPayload.setErrorMessage(failure.getMessage());
				rawPayloadRepository.save(savedRawPayload);
				recoveryAiAnalysisService.recordBatchProcessingFailure(savedBatch, failure);
				return new HealthAutoExportIngestResponse(savedBatch.getId(), receivedAt, "STORED_WITH_WARNING_NO_SAMPLES");
			}
			LOGGER.info("Health Auto Export batch automatic processing started. batchId={}", savedBatch.getId());
			dailyReportGenerationService.processBatch(savedBatch.getId());
			savedRawPayload.setProcessingStatus(HealthRawPayloadProcessingStatus.PROCESSED);
			rawPayloadRepository.save(savedRawPayload);
		} catch (RuntimeException ex) {
			LOGGER.warn("Health Auto Export batch automatic processing failed. batchId={}", savedBatch.getId(), ex);
			savedRawPayload.setProcessingStatus(HealthRawPayloadProcessingStatus.FAILED);
			savedRawPayload.setErrorMessage(ex.getMessage());
			rawPayloadRepository.save(savedRawPayload);
			recoveryAiAnalysisService.recordBatchProcessingFailure(savedBatch, ex);
		}

		return new HealthAutoExportIngestResponse(savedBatch.getId(), receivedAt, "STORED");
	}

	private String toRawJson(JsonNode payload) {
		try {
			return objectMapper.writeValueAsString(payload);
		} catch (JacksonException ex) {
			throw new IllegalArgumentException("Invalid Health Auto Export payload", ex);
		}
	}

	private String detectDateRange(JsonNode payload) {
		List<String> values = new ArrayList<>();
		collectDateValues(payload, values, 0);
		if (values.isEmpty()) {
			return null;
		}
		values.sort(Comparator.naturalOrder());
		return "{\"min\":\"" + values.get(0) + "\",\"max\":\"" + values.get(values.size() - 1) + "\",\"samples\":" + values.size() + "}";
	}

	private void collectDateValues(JsonNode node, List<String> values, int depth) {
		if (node == null || node.isNull() || depth > 10) {
			return;
		}
		if (node.isArray()) {
			for (JsonNode item : node) {
				collectDateValues(item, values, depth + 1);
			}
			return;
		}
		if (!node.isObject()) {
			return;
		}
		for (var entry : node.properties()) {
			String field = entry.getKey().toLowerCase(java.util.Locale.ROOT);
			JsonNode value = entry.getValue();
			if ((field.contains("date") || field.contains("time") || field.equals("start") || field.equals("end"))
					&& value.isValueNode() && !value.asText().isBlank()) {
				values.add(value.asText());
			}
			collectDateValues(value, values, depth + 1);
		}
	}
}
