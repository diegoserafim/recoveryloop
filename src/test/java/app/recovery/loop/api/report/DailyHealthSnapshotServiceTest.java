package app.recovery.loop.api.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.ingestion.HealthDataSource;
import app.recovery.loop.api.metrics.HealthMetricSample;

class DailyHealthSnapshotServiceTest {

	private final DailyHealthSnapshotService service = new DailyHealthSnapshotService();

	@Test
	void mapsHeartRateVariabilitySampleToHrvAvg() {
		HealthMetricSample hrv = sample("heart_rate_variability_sdnn", BigDecimal.valueOf(42.5));

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-08"),
				List.of(hrv),
				ZoneOffset.UTC,
				List.of(batch("""
						{"data":{"metrics":[{"name":"heart_rate_variability","units":"ms","data":[{"qty":42.5,"date":"2026-05-08 00:00:00 +0000"}]}]}}
						""")));

		assertThat(snapshot.hrvAvg()).isEqualByComparingTo("42.50");
		assertThat(snapshot.metricsDetected().get("heart_rate_variability_sdnn").status())
				.isEqualTo(MetricAvailabilityStatus.FOUND_TODAY);
	}

	@Test
	void doesNotMarkHrvAbsentWhenHeartRateVariabilityIsPresentButEmpty() {
		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-08"),
				List.of(),
				ZoneOffset.UTC,
				List.of(batch("""
						{"data":{"metrics":[{"name":"heart_rate_variability","units":"ms","data":[]}]}}
						""")));

		MetricDetection hrvDetection = snapshot.metricsDetected().get("heart_rate_variability_sdnn");
		assertThat(snapshot.hrvAvg()).isNull();
		assertThat(hrvDetection.status()).isEqualTo(MetricAvailabilityStatus.SENT_EMPTY);
		assertThat(hrvDetection.status()).isNotEqualTo(MetricAvailabilityStatus.NOT_SENT);
	}

	@Test
	void doesNotSumMultipleDaysOfStepsAsToday() {
		HealthMetricSample todaySteps = sample("steps", BigDecimal.valueOf(1200), "2026-05-11T08:00:00Z", "count");
		HealthMetricSample previousSteps = sample("steps", BigDecimal.valueOf(5000), "2026-05-10T08:00:00Z", "count");

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-11"),
				List.of(todaySteps, previousSteps),
				ZoneId.of("Europe/Lisbon"),
				List.of());

		assertThat(snapshot.steps()).isEqualByComparingTo("1200.00");
		assertThat(snapshot.healthSummary().stepsSummary().value()).isEqualByComparingTo("1200.00");
	}

	@Test
	void marksStepOutlierAsSuspiciousAndExcludesItFromSnapshotConclusion() {
		HealthMetricSample steps = sample("steps", BigDecimal.valueOf(87376), "2026-05-11T08:00:00Z", "count");

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-11"),
				List.of(steps),
				ZoneId.of("Europe/Lisbon"),
				List.of());

		assertThat(snapshot.steps()).isNull();
		assertThat(snapshot.healthSummary().suspiciousMetrics()).contains("steps");
		assertThat(snapshot.healthSummary().dataQualityWarnings()).contains("dados de passos inconsistentes; não foram usados para conclusão");
		assertThat(snapshot.healthSummary().stepsSummary().confidenceLevel()).isEqualTo(MetricConfidenceLevel.SUSPICIOUS);
	}

	@Test
	void findsSleepCrossingMidnightInLastNightWindow() {
		HealthMetricSample rem = sample("sleep_rem", BigDecimal.valueOf(1.5), "2026-05-10T22:30:00Z", "hr");
		rem.setEndTime(Instant.parse("2026-05-11T06:30:00Z"));
		HealthMetricSample core = sample("sleep_core", BigDecimal.valueOf(5), "2026-05-10T22:30:00Z", "hr");
		core.setEndTime(Instant.parse("2026-05-11T06:30:00Z"));
		HealthMetricSample total = sample("sleep_duration", BigDecimal.valueOf(6.5), "2026-05-10T22:30:00Z", "hr");
		total.setEndTime(Instant.parse("2026-05-11T06:30:00Z"));

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-10"),
				List.of(rem, core, total),
				ZoneId.of("Europe/Lisbon"),
				List.of());

		assertThat(snapshot.sleepTotalMinutes()).isEqualTo(390);
		assertThat(snapshot.remMinutes()).isEqualTo(90);
		assertThat(snapshot.healthSummary().sleepSummary().coreMinutes()).isEqualTo(300);
		assertThat(snapshot.healthSummary().sleepSummary().confidenceLevel()).isEqualTo(MetricConfidenceLevel.HIGH);
	}

	@Test
	void marksHrvLowConfidenceWithFewSamples() {
		HealthMetricSample hrv = sample("heart_rate_variability_sdnn", BigDecimal.valueOf(44), "2026-05-11T05:00:00Z", "ms");

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-11"),
				List.of(hrv),
				ZoneId.of("Europe/Lisbon"),
				List.of());

		assertThat(snapshot.healthSummary().hrvSummary().sampleCount()).isEqualTo(1);
		assertThat(snapshot.healthSummary().hrvSummary().confidenceLevel()).isEqualTo(MetricConfidenceLevel.LOW);
		assertThat(snapshot.healthSummary().dataQualityWarnings()).contains("HRV com baixa confiabilidade por quantidade insuficiente de amostras");
	}

	@Test
	void reportForPreviousDayDoesNotUseUploadDayActivityAsMainMetric() {
		HealthMetricSample reportDateSteps = sample("steps", BigDecimal.valueOf(4200), "2026-05-10T14:00:00Z", "count");
		HealthMetricSample uploadDaySteps = sample("steps", BigDecimal.valueOf(900), "2026-05-11T09:00:00Z", "count");
		HealthMetricSample reportDateEnergy = sample("active_energy", BigDecimal.valueOf(520), "2026-05-10T18:00:00Z", "kcal");
		HealthMetricSample uploadDayEnergy = sample("active_energy", BigDecimal.valueOf(40), "2026-05-11T09:00:00Z", "kcal");

		DailyHealthSnapshot snapshot = service.build(
				LocalDate.parse("2026-05-10"),
				LocalDate.parse("2026-05-11"),
				List.of(reportDateSteps, uploadDaySteps, reportDateEnergy, uploadDayEnergy),
				ZoneId.of("Europe/Lisbon"),
				List.of());

		assertThat(snapshot.steps()).isEqualByComparingTo("4200.00");
		assertThat(snapshot.activeEnergy()).isEqualByComparingTo("520.00");
		assertThat(snapshot.healthSummary().uploadDate()).isEqualTo(LocalDate.parse("2026-05-11"));
		assertThat(snapshot.healthSummary().activityWindowStart()).contains("2026-05-10T00:00");
	}

	private HealthMetricSample sample(String metricType, BigDecimal value) {
		return sample(metricType, value, "2026-05-08T08:00:00Z", "ms");
	}

	private HealthMetricSample sample(String metricType, BigDecimal value, String startTime, String unit) {
		HealthMetricSample sample = new HealthMetricSample();
		sample.setBatchId(UUID.randomUUID());
		sample.setTenantId(UUID.randomUUID());
		sample.setPatientProfileId(UUID.randomUUID());
		sample.setMetricType(metricType);
		sample.setValueNumeric(value);
		sample.setUnit(unit);
		sample.setStartTime(Instant.parse(startTime));
		sample.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		return sample;
	}

	private HealthDataBatch batch(String payloadJson) {
		HealthDataBatch batch = new HealthDataBatch();
		batch.setId(UUID.randomUUID());
		batch.setTenantId(UUID.randomUUID());
		batch.setPatientProfileId(UUID.randomUUID());
		batch.setSource(HealthDataSource.HEALTH_AUTO_EXPORT);
		batch.setReceivedAt(Instant.parse("2026-05-08T12:00:00Z"));
		batch.setPayloadJson(payloadJson);
		return batch;
	}
}
