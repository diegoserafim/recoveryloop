package app.recovery.loop.api.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ReportPromptBuilderTest {

	private final ReportPromptBuilder builder = new ReportPromptBuilder();

	@Test
	void promptContainsHrvWhenHrvIsPresent() {
		String prompt = builder.build(snapshot(), preferences(ReportStyle.BALANCED));

		assertThat(prompt).contains("- HRV média: 41.2 ms");
		assertThat(prompt).contains("- Média de HRV: 39.8 ms");
		assertThat(prompt).doesNotContain("- HRV: não enviado pelo dispositivo");
	}

	@Test
	void promptContainsSleepDataWhenSleepIsPresent() {
		String prompt = builder.build(snapshot(), preferences(ReportStyle.BALANCED));

		assertThat(prompt).contains("- Sono total: 430 min");
		assertThat(prompt).contains("- Sono acordado/profundo/REM/core: 24 min / 62 min / 91 min");
	}

	@Test
	void promptAsksForShortReportWithWatchDataSection() {
		String prompt = builder.build(snapshot(), preferences(ReportStyle.SIMPLE));

		assertThat(prompt).contains("Gere um relatório curto");
		assertThat(prompt).contains("2. Dados do relógio");
		assertThat(prompt).contains("6. Recomendações para hoje");
	}

	@Test
	void promptCanBeLoadedFromDatabaseTemplate() {
		ReportPromptTemplateRepository repository = mock(ReportPromptTemplateRepository.class);
		ReportPromptTemplate template = new ReportPromptTemplate();
		template.setTemplateKey(ReportPromptBuilder.DAILY_REPORT_TEMPLATE_KEY);
		template.setTemplateText("Template DB {{reportDate}}\n{{watchData}}\n{{quality}}");
		template.setEnabled(true);
		when(repository.findByTemplateKeyAndEnabledTrue(ReportPromptBuilder.DAILY_REPORT_TEMPLATE_KEY))
				.thenReturn(Optional.of(template));

		String prompt = new ReportPromptBuilder(repository).build(snapshot(), preferences(ReportStyle.BALANCED));

		assertThat(prompt).startsWith("Template DB 2026-05-08");
		assertThat(prompt).contains("- Passos totais no dia: 4210 passos");
		assertThat(prompt).contains("- Métricas encontradas:");
	}

	@Test
	void promptWarnsModelNotToTreatMissingOrSuspiciousMetricsAsReal() {
		Map<String, BigDecimal> sevenDayAverages = new LinkedHashMap<>();
		sevenDayAverages.put("steps", BigDecimal.valueOf(34));
		Map<String, MetricDetection> detections = new LinkedHashMap<>();
		detections.put("steps", found("steps"));
		detections.put("heart_rate_variability_sdnn", new MetricDetection("heart_rate_variability_sdnn", MetricAvailabilityStatus.NOT_SENT, 0, null, "missing"));
		DailyHealthSummary summary = new DailyHealthSummary(
				LocalDate.parse("2026-05-11"),
				"Europe/Lisbon",
				UUID.randomUUID(),
				2,
				2,
				java.util.List.of("steps"),
				java.util.List.of("heart_rate_variability_sdnn"),
				java.util.List.of("steps"),
				new SleepSummary("2026-05-10T18:00+01:00[Europe/Lisbon]", "2026-05-11T12:00+01:00[Europe/Lisbon]", null, null, null, null, null, null, null, 0, MetricConfidenceLevel.UNAVAILABLE, "não havia dados de sono no payload bruto", java.util.List.of()),
				new HrvSummary(null, null, null, null, 0, MetricConfidenceLevel.UNAVAILABLE, java.util.List.of()),
				new NumericMetricSummary(null, null, null, null, 0, MetricConfidenceLevel.UNAVAILABLE, java.util.List.of()),
				new NumericMetricSummary(BigDecimal.valueOf(87376), BigDecimal.valueOf(34), BigDecimal.valueOf(87376), BigDecimal.valueOf(87376), 1, MetricConfidenceLevel.SUSPICIOUS, java.util.List.of("dados de passos inconsistentes; não foram usados para conclusão")),
				new NumericMetricSummary(null, null, null, null, 0, MetricConfidenceLevel.UNAVAILABLE, java.util.List.of()),
				new NumericMetricSummary(null, null, null, null, 0, MetricConfidenceLevel.UNAVAILABLE, java.util.List.of()),
				java.util.List.of("dados de passos inconsistentes; não foram usados para conclusão"),
				detections);
		DailyHealthSnapshot snapshot = new DailyHealthSnapshot(
				LocalDate.parse("2026-05-11"),
				null, null, null, null, null, null, null, null, null, null, null, null,
				sevenDayAverages,
				detections,
				summary);

		String prompt = builder.build(snapshot, preferences(ReportStyle.BALANCED));

		assertThat(prompt).contains("Métricas suspeitas: steps");
		assertThat(prompt).contains("dados de passos inconsistentes; não foram usados para conclusão");
		assertThat(prompt).contains("Não inventar dados ausentes");
		assertThat(prompt).contains("Não recomendar aumento de esforço físico com dados suspeitos");
	}

	@Test
	void advancedStyleIncludesDetailedSections() {
		String prompt = builder.build(snapshot(), preferences(ReportStyle.ADVANCED));

		assertThat(prompt).contains("- Estilo: ADVANCED");
		assertThat(prompt).contains("Sono e recuperação");
		assertThat(prompt).contains("Atividade e carga");
	}

	private DailyHealthSnapshot snapshot() {
		Map<String, BigDecimal> sevenDayAverages = new LinkedHashMap<>();
		sevenDayAverages.put("sleepTotalMinutes", BigDecimal.valueOf(410));
		sevenDayAverages.put("hrvAvg", BigDecimal.valueOf(39.8));
		sevenDayAverages.put("heartRateAvg", BigDecimal.valueOf(64.3));
		sevenDayAverages.put("steps", BigDecimal.valueOf(3500));

		Map<String, MetricDetection> detections = new LinkedHashMap<>();
		detections.put("sleep_duration", found("sleep_duration"));
		detections.put("sleep_awake", found("sleep_awake"));
		detections.put("sleep_deep", found("sleep_deep"));
		detections.put("sleep_rem", found("sleep_rem"));
		detections.put("heart_rate_variability_sdnn", found("heart_rate_variability_sdnn"));
		detections.put("heart_rate", found("heart_rate"));
		detections.put("heart_rate_min", found("heart_rate_min"));
		detections.put("heart_rate_max", found("heart_rate_max"));
		detections.put("steps", found("steps"));
		detections.put("active_energy", found("active_energy"));
		detections.put("urine_events", found("urine_events"));
		detections.put("catheterization_events", found("catheterization_events"));

		return new DailyHealthSnapshot(
				LocalDate.parse("2026-05-08"),
				430,
				24,
				62,
				91,
				BigDecimal.valueOf(41.2),
				BigDecimal.valueOf(63.4),
				BigDecimal.valueOf(51),
				BigDecimal.valueOf(112),
				BigDecimal.valueOf(4210),
				BigDecimal.valueOf(512),
				4,
				3,
				sevenDayAverages,
				detections);
	}

	private MetricDetection found(String metric) {
		return new MetricDetection(metric, MetricAvailabilityStatus.FOUND_TODAY, 1, Instant.parse("2026-05-08T08:00:00Z"), "found");
	}

	private UserReportPreferences preferences(ReportStyle style) {
		UserReportPreferences preferences = UserReportPreferences.defaults(UUID.randomUUID());
		preferences.setReportStyle(style);
		preferences.setTone(ReportTone.FRIENDLY);
		preferences.setIncludeScores(true);
		preferences.setIncludeRecommendations(true);
		preferences.setIncludeRawNumbers(true);
		preferences.setMaxLength(ReportMaxLength.MEDIUM);
		return preferences;
	}
}
