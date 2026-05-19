package app.recovery.loop.api.report;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthDataBatchRepository;
import app.recovery.loop.api.ingestion.HealthMetricSampleExtractionService;
import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;

@RestController
@RequestMapping("/api/v1/admin/batches")
class BatchSummaryDebugController {

	private final HealthDataBatchRepository batchRepository;
	private final HealthMetricSampleRepository sampleRepository;
	private final HealthMetricSampleExtractionService extractionService;
	private final HealthDataBatchSummaryExtractor batchSummaryExtractor;
	private final HealthMetricSampleSummaryExtractor sampleSummaryExtractor;

	BatchSummaryDebugController(
			HealthDataBatchRepository batchRepository,
			HealthMetricSampleRepository sampleRepository,
			HealthMetricSampleExtractionService extractionService,
			HealthDataBatchSummaryExtractor batchSummaryExtractor,
			HealthMetricSampleSummaryExtractor sampleSummaryExtractor) {
		this.batchRepository = batchRepository;
		this.sampleRepository = sampleRepository;
		this.extractionService = extractionService;
		this.batchSummaryExtractor = batchSummaryExtractor;
		this.sampleSummaryExtractor = sampleSummaryExtractor;
	}

	@GetMapping("/{batchId}/summary-debug")
	Map<String, Object> summaryDebug(@PathVariable UUID batchId) {
		HealthDataBatch batch = batchRepository.findById(batchId)
				.orElseThrow(() -> new IllegalArgumentException("Health data batch not found: " + batchId));
		HealthMetricSampleExtractionService.ExtractionResult preview = extractionService.preview(batch);
		List<HealthMetricSample> persistedSamples = sampleRepository.findByBatchId(batchId);
		List<HealthMetricSample> samples = persistedSamples.isEmpty() ? preview.samples() : persistedSamples;
		LocalDate reportDate = LocalDate.ofInstant(batch.getReceivedAt(), java.time.ZoneId.systemDefault());
		Map<String, Object> openClawSummary = new LinkedHashMap<>();
		openClawSummary.put("data", reportDate);
		openClawSummary.put("batchesUsadosNoResumo", 1);
		openClawSummary.put("healthDataResumo", batchSummaryExtractor.summarize(List.of(batch), reportDate, java.time.ZoneId.systemDefault()));
		openClawSummary.put("healthMetricSamplesResumo", sampleSummaryExtractor.summarize(samples, reportDate, java.time.ZoneId.systemDefault()));

		Map<String, Object> response = new LinkedHashMap<>();
		response.put("batchId", batch.getId());
		response.put("rawTopLevelKeys", preview.topLevelKeys());
		response.put("metricTypesDetectados", preview.metricTypesDetected());
		response.put("samplesExtraidosPorMetricType", preview.samplesByMetricType());
		response.put("samplesPersistidos", persistedSamples.size());
		response.put("resumoEnviadoAoOpenClaw", openClawSummary);
		return response;
	}
}
