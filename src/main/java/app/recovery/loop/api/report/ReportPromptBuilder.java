package app.recovery.loop.api.report;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ReportPromptBuilder {

	static final String DAILY_REPORT_TEMPLATE_KEY = "daily_report_openclaw";

	private static final String DEFAULT_TEMPLATE = """
			PERFIL:
			- Nome: Diego
			- Contexto clínico: acompanhamento de recuperação funcional e bem-estar
			- Estilo: {{reportStyle}}
			- Tom: {{tone}}
			- Tamanho máximo: {{maxLength}}

			ESCOPO:
			- Data analisada: {{reportDate}}
			- Data do upload: {{uploadDate}}
			- Timezone: {{timezone}}
			- O relatório deve falar da data analisada, não do dia do upload.

			DADOS EXTRAÍDOS DO RELÓGIO:
			{{watchData}}

			COMPARAÇÃO RECENTE:
			{{comparison}}

			QUALIDADE DOS DADOS:
			{{quality}}

			REGRAS OBRIGATÓRIAS DE SEGURANÇA E QUALIDADE:
			- Não inventar dados ausentes.
			- Não afirmar que algo está bom, estável ou adequado quando a métrica estiver marcada como suspeita, baixa confiabilidade ou indisponível.
			- Não fazer diagnóstico médico.
			- Não recomendar aumento de esforço físico com dados suspeitos.
			- Para passos e energia ativa, use o total diário, não a média por amostra.
			- Para frequência cardíaca e HRV, use média/min/max conforme disponível.
			- Quando houver poucos dias válidos na comparação, diga que a tendência tem baixa robustez.
			- Se passos estiverem suspeitos, diga que não foram usados para conclusão.

			TAREFA:
			Gere um relatório curto, em português, com no máximo 6 blocos:
			1. Resumo rápido
			2. Dados do relógio
			3. Sono e recuperação
			4. Atividade e carga
			5. Pontos de atenção
			6. Recomendações para hoje
			""";

	private ReportPromptTemplateRepository templateRepository;

	public ReportPromptBuilder() {
	}

	@Autowired
	ReportPromptBuilder(ReportPromptTemplateRepository templateRepository) {
		this.templateRepository = templateRepository;
	}

	String build(DailyHealthSnapshot snapshot, UserReportPreferences preferences) {
		DailyHealthSummary summary = snapshot.healthSummary();
		return render(resolveTemplate(), variables(snapshot, preferences, summary));
	}

	private String resolveTemplate() {
		if (templateRepository == null) {
			return DEFAULT_TEMPLATE;
		}
		return templateRepository.findByTemplateKeyAndEnabledTrue(DAILY_REPORT_TEMPLATE_KEY)
				.map(ReportPromptTemplate::getTemplateText)
				.filter(template -> !template.isBlank())
				.orElse(DEFAULT_TEMPLATE);
	}

	private Map<String, String> variables(DailyHealthSnapshot snapshot, UserReportPreferences preferences, DailyHealthSummary summary) {
		Map<String, String> values = new LinkedHashMap<>();
		values.put("reportStyle", preferences.getReportStyle().toString());
		values.put("tone", preferences.getTone().toString());
		values.put("maxLength", preferences.getMaxLength().toString());
		values.put("reportDate", snapshot.date().toString());
		values.put("uploadDate", summary == null || summary.uploadDate() == null ? "não informado" : summary.uploadDate().toString());
		values.put("timezone", summary == null ? "não informado" : summary.timezone());
		values.put("watchData", watchData(snapshot, summary));
		values.put("comparison", comparison(snapshot, summary));
		values.put("quality", quality(snapshot, summary));
		return values;
	}

	private String render(String template, Map<String, String> values) {
		String result = template;
		for (Map.Entry<String, String> entry : values.entrySet()) {
			result = result.replace("{{" + entry.getKey() + "}}", entry.getValue());
		}
		return result;
	}

	private String watchData(DailyHealthSnapshot snapshot, DailyHealthSummary summary) {
		return """
				- Sono total: %s
				- Sono acordado/profundo/REM/core: %s / %s / %s / %s
				- HRV média: %s; amostras=%s; confiança=%s
				- Frequência cardíaca média/min/max: %s / %s / %s
				- Passos totais no dia: %s
				- Energia ativa total no dia: %s
				- Registros urinários: %s
				- Sessões de cateterização: %s
				""".formatted(
				value("sleep_duration", snapshot.sleepTotalMinutes(), "min", snapshot),
				value("sleep_awake", snapshot.awakeMinutes(), "min", snapshot),
				value("sleep_deep", snapshot.deepMinutes(), "min", snapshot),
				value("sleep_rem", snapshot.remMinutes(), "min", snapshot),
				summary == null ? "não disponível" : value("sleep_core", summary.sleepSummary().coreMinutes(), "min", snapshot),
				value("heart_rate_variability_sdnn", snapshot.hrvAvg(), "ms", snapshot),
				summary == null ? "não informado" : summary.hrvSummary().sampleCount(),
				summary == null ? "não informado" : summary.hrvSummary().confidenceLevel(),
				value("heart_rate", snapshot.heartRateAvg(), "bpm", snapshot),
				value("heart_rate_min", snapshot.heartRateMin(), "bpm", snapshot),
				value("heart_rate_max", snapshot.heartRateMax(), "bpm", snapshot),
				value("steps", snapshot.steps(), "passos", snapshot),
				value("active_energy", snapshot.activeEnergy(), null, snapshot),
				value("urine_events", snapshot.urineEvents(), "evento(s)", snapshot),
				value("catheterization_events", snapshot.catheterizationEvents(), "sessão(ões)", snapshot));
	}

	private String comparison(DailyHealthSnapshot snapshot, DailyHealthSummary summary) {
		return """
				- Média de sono: %s
				- Média de HRV: %s
				- Média de frequência cardíaca: %s
				- Média de passos: %s
				- Média de energia ativa: %s
				- Dias válidos usados nas médias: %s
				""".formatted(
				average(snapshot, "sleepTotalMinutes", "min"),
				average(snapshot, "hrvAvg", "ms"),
				average(snapshot, "heartRateAvg", "bpm"),
				average(snapshot, "steps", "passos"),
				average(snapshot, "activeEnergy", "unidade original"),
				summary == null ? "não informado" : summary.validDaysUsedInAverages());
	}

	private String quality(DailyHealthSnapshot snapshot, DailyHealthSummary summary) {
		return """
				- Métricas encontradas: %s
				- Métricas ausentes: %s
				- Métricas parciais: %s
				- Métricas suspeitas: %s
				- Warnings: %s
				- Registros brutos: %s
				- Amostras normalizadas: %s
				""".formatted(
				metricsWithStatus(snapshot, MetricAvailabilityStatus.FOUND_TODAY),
				metricsWithStatus(snapshot, MetricAvailabilityStatus.NOT_SENT),
				partialMetrics(snapshot),
				summary == null || summary.suspiciousMetrics().isEmpty() ? "nenhuma" : String.join(", ", summary.suspiciousMetrics()),
				summary == null || summary.dataQualityWarnings().isEmpty() ? "nenhum" : String.join("; ", summary.dataQualityWarnings()),
				summary == null ? "não informado" : summary.rawRecordCount(),
				summary == null ? "não informado" : summary.parsedRecordCount());
	}

	private String value(String metricType, Object value, String unit, DailyHealthSnapshot snapshot) {
		if (value != null) {
			return unit == null ? value.toString() : value + " " + unit;
		}
		MetricDetection detection = snapshot.metricsDetected().get(metricType);
		if (detection == null) {
			return "não enviado pelo dispositivo";
		}
		return switch (detection.status()) {
			case FOUND_TODAY -> "disponível no snapshot";
			case ONLY_IN_PREVIOUS_DAYS -> "não disponível hoje, mas há histórico recente";
			case SENT_EMPTY -> "enviado pelo dispositivo, mas vazio";
			case PARSER_UNRECOGNIZED -> "enviado pelo dispositivo, mas não normalizado pelo parser";
			case NOT_SENT -> "não enviado pelo dispositivo";
		};
	}

	private String average(DailyHealthSnapshot snapshot, String key, String unit) {
		Object value = snapshot.sevenDayAverages().get(key);
		if (value == null) {
			return "não disponível";
		}
		return value + " " + unit;
	}

	private String metricsWithStatus(DailyHealthSnapshot snapshot, MetricAvailabilityStatus status) {
		String metrics = snapshot.metricsDetected().values().stream()
				.filter(detection -> detection.status() == status)
				.map(MetricDetection::metric)
				.sorted()
				.collect(Collectors.joining(", "));
		return metrics.isBlank() ? "nenhuma" : metrics;
	}

	private String partialMetrics(DailyHealthSnapshot snapshot) {
		String metrics = snapshot.metricsDetected().values().stream()
				.filter(detection -> detection.status() == MetricAvailabilityStatus.ONLY_IN_PREVIOUS_DAYS
						|| detection.status() == MetricAvailabilityStatus.SENT_EMPTY
						|| detection.status() == MetricAvailabilityStatus.PARSER_UNRECOGNIZED)
				.map(detection -> detection.metric() + " (" + detection.status() + ")")
				.sorted()
				.collect(Collectors.joining(", "));
		return metrics.isBlank() ? "nenhuma" : metrics;
	}

}
