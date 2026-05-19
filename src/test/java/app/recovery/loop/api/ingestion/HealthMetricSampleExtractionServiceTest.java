package app.recovery.loop.api.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.recovery.loop.api.metrics.HealthMetricSample;
import app.recovery.loop.api.metrics.HealthMetricSampleRepository;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class HealthMetricSampleExtractionServiceTest {

	@Mock
	private HealthMetricSampleRepository sampleRepository;

	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void extractsHealthAutoExportMetricsIntoSamples() {
		HealthDataBatch batch = batch("""
				{
				  "data": {
				    "metrics": [
				      {"name":"active_energy","units":"kJ","data":[{"qty":833.09,"date":"2026-05-08 00:00:00 +0100","source":"Apple Watch"}]},
				      {"name":"heart_rate","units":"count/min","data":[{"Avg":63.27,"Min":50,"Max":114,"date":"2026-05-08 00:00:00 +0100","source":"Apple Watch"}]},
				      {"name":"heart_rate_variability","units":"ms","data":[{"qty":41.2,"date":"2026-05-08 00:00:00 +0100","source":"Apple Watch"}]},
				      {"name":"sleep_analysis","units":"hr","data":[{"rem":1.2,"core":4.1,"deep":0.9,"awake":0.3,"sleepStart":"2026-05-07 23:10:00 +0100","sleepEnd":"2026-05-08 07:30:00 +0100","date":"2026-05-08 00:00:00 +0100","source":"Apple Watch"}]},
				      {"name":"step_count","units":"count","data":[{"qty":3215,"date":"2026-05-08 00:00:00 +0100","source":"Apple Watch"}]},
				      {"name":"resting_heart_rate","units":"count/min","data":[{"qty":55,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"walking_running_distance","units":"km","data":[{"qty":2.4,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"apple_exercise_time","units":"min","data":[{"qty":18,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"respiratory_rate","units":"count/min","data":[{"qty":15.8,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"oxygen_saturation","units":"%","data":[{"qty":97,"date":"2026-05-08 00:00:00 +0100"}]}
				    ]
				  }
				}
				""");
		when(sampleRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
		HealthMetricSampleExtractionService service = new HealthMetricSampleExtractionService(sampleRepository, objectMapper);

		HealthMetricSampleExtractionService.ExtractionResult result = service.extractAndSave(batch);

		ArgumentCaptor<List<HealthMetricSample>> samplesCaptor = ArgumentCaptor.forClass(List.class);
		verify(sampleRepository).deleteByBatchId(batch.getId());
		verify(sampleRepository).saveAll(samplesCaptor.capture());
		List<HealthMetricSample> samples = samplesCaptor.getValue();

		assertThat(result.savedCount()).isEqualTo(samples.size());
		assertThat(samples).extracting(HealthMetricSample::getMetricType)
				.contains(
						"active_energy",
						"heart_rate",
						"heart_rate_variability_sdnn",
						"sleep_duration",
						"sleep_rem",
						"sleep_core",
						"sleep_deep",
						"steps",
						"resting_heart_rate",
						"walking_running_distance",
						"exercise",
						"respiratory_rate",
						"blood_oxygen");
		assertThat(samples).allSatisfy(sample -> {
			assertThat(sample.getBatchId()).isEqualTo(batch.getId());
			assertThat(sample.getPatientProfileId()).isEqualTo(batch.getPatientProfileId());
			assertThat(sample.getValueNumeric()).isNotNull();
			assertThat(sample.getStartTime()).isNotNull();
			assertThat(sample.getSource()).isEqualTo(HealthDataSource.HEALTH_AUTO_EXPORT);
			assertThat(sample.getRawMetadataJson()).contains("originalMetricName");
		});
	}

	@Test
	void mapsAlternateMetricNamesFromAppleHealthAndAutoExport() {
		HealthDataBatch batch = batch("""
				{
				  "data": {
				    "metrics": [
				      {"name":"Heart Rate Variability","units":"ms","data":[{"qty":44,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"Heart Rate Variability SDNN","units":"ms","data":[{"qty":45,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"walking + running distance","units":"km","data":[{"qty":2.1,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"step count","units":"count","data":[{"qty":2200,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"sleep analysis","units":"hr","data":[{"value":"HKCategoryValueSleepAnalysisAsleepREM","start":"2026-05-07T23:00:00Z","end":"2026-05-08T00:00:00Z"}]},
				      {"name":"active energy burned","units":"kcal","data":[{"qty":300,"date":"2026-05-08 00:00:00 +0100"}]},
				      {"name":"heart rate","units":"count/min","data":[{"Avg":62,"date":"2026-05-08 00:00:00 +0100"}]}
				    ]
				  }
				}
				""");
		when(sampleRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
		HealthMetricSampleExtractionService service = new HealthMetricSampleExtractionService(sampleRepository, objectMapper);

		service.extractAndSave(batch);

		ArgumentCaptor<List<HealthMetricSample>> samplesCaptor = ArgumentCaptor.forClass(List.class);
		verify(sampleRepository).saveAll(samplesCaptor.capture());
		assertThat(samplesCaptor.getValue()).extracting(HealthMetricSample::getMetricType)
				.contains(
						"heart_rate_variability_sdnn",
						"walking_running_distance",
						"steps",
						"sleep_rem",
						"sleep_duration",
						"active_energy",
						"heart_rate");
	}

	@Test
	void skipsSamplesAlreadyStoredByIdempotencyHash() {
		HealthDataBatch batch = batch("""
				{"data":{"metrics":[{"name":"step_count","units":"count","data":[{"qty":2200,"date":"2026-05-08 00:00:00 +0100"}]}]}}
				""");
		when(sampleRepository.findExistingSampleHashes(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
		HealthMetricSampleExtractionService service = new HealthMetricSampleExtractionService(sampleRepository, objectMapper);

		HealthMetricSampleExtractionService.ExtractionResult result = service.extractAndSave(batch);

		assertThat(result.extractedCount()).isEqualTo(1);
		assertThat(result.savedCount()).isZero();
		verify(sampleRepository).deleteByBatchId(batch.getId());
		verify(sampleRepository, never()).saveAll(anyList());
	}

	private HealthDataBatch batch(String payloadJson) {
		HealthDataBatch batch = new HealthDataBatch();
		batch.setId(UUID.randomUUID());
		batch.setTenantId(UUID.randomUUID());
		batch.setPatientProfileId(UUID.randomUUID());
		batch.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		batch.setReceivedAt(Instant.parse("2026-05-08T13:53:37Z"));
		batch.setPayloadJson(payloadJson);
		return batch;
	}
}
