package app.recovery.loop.api.ai;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.recovery.loop.api.ingestion.HealthDataBatch;
import app.recovery.loop.api.report.DailyReport;
import app.recovery.loop.api.report.DailyReportRepository;
import app.recovery.loop.api.report.DailyReportStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Service
public class RecoveryAiAnalysisService {

	private static final Logger LOGGER = LoggerFactory.getLogger(RecoveryAiAnalysisService.class);
	private static final String PROVIDER = "OPENCLAW";

	private final OpenClawClient openClawClient;
	private final DailyReportRepository dailyReportRepository;
	private final AiRunLogRepository aiRunLogRepository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	RecoveryAiAnalysisService(
			OpenClawClient openClawClient,
			DailyReportRepository dailyReportRepository,
			AiRunLogRepository aiRunLogRepository,
			ObjectMapper objectMapper,
			Clock clock) {
		this.openClawClient = openClawClient;
		this.dailyReportRepository = dailyReportRepository;
		this.aiRunLogRepository = aiRunLogRepository;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Transactional
	public DailyReport analyzeAndStore(DailyReport report) {
		AiRunLog runLog = createRunLog(report);
		String prompt = buildPrompt(report.getSummaryJson());
		runLog.setRequestSummaryJson(report.getSummaryJson());
		runLog.setRequestPrompt(prompt);
		try {
			LOGGER.info("OpenClaw call started. reportId={} tenantId={} patientProfileId={}",
					report.getId(), report.getTenantId(), report.getPatientProfileId());
			LOGGER.info("OpenClaw prompt prepared. userId={} reportStyle={} metricsIncluded={} metricsMissing={} promptLength={}",
					report.getPatientProfileId(),
					reportStyle(report.getSummaryJson()),
					metricsByStatus(report.getSummaryJson(), "FOUND_TODAY"),
					metricsByStatus(report.getSummaryJson(), "NOT_SENT"),
					prompt.length());
			OpenClawAnalysisResult result = openClawClient.generateClinicalWellnessReport(prompt);
			report.setAiReportText(result.text());
			report.setStatus(DailyReportStatus.READY);
			runLog.setModel(result.model());
			runLog.setResponseText(result.rawResponse());
			runLog.setStatus(AiRunStatus.SUCCEEDED);
			LOGGER.info("OpenClaw response received. reportId={} responseText={}", report.getId(), result.rawResponse());
			LOGGER.info("OpenClaw call finished. reportId={} tenantId={} patientProfileId={} status={}",
					report.getId(), report.getTenantId(), report.getPatientProfileId(), runLog.getStatus());
		} catch (RuntimeException ex) {
			LOGGER.warn("OpenClaw analysis failed. reportId={} tenantId={} patientProfileId={}",
					report.getId(), report.getTenantId(), report.getPatientProfileId(), ex);
			report.setAiReportText(fallbackText());
			report.setStatus(DailyReportStatus.FAILED);
			runLog.setErrorMessage(ex.getMessage());
			runLog.setStatus(AiRunStatus.FAILED);
		} finally {
			runLog.setCompletedAt(Instant.now(clock));
		}

		aiRunLogRepository.save(runLog);
		return dailyReportRepository.save(report);
	}

	@Transactional
	public void recordBatchProcessingFailure(HealthDataBatch batch, RuntimeException ex) {
		AiRunLog runLog = new AiRunLog();
		Instant now = Instant.now(clock);
		runLog.setTenantId(batch.getTenantId());
		runLog.setPatientProfileId(batch.getPatientProfileId());
		runLog.setProvider(PROVIDER);
		runLog.setModel(OpenClawClient.DEFAULT_MODEL);
		runLog.setRequestSummaryJson("batchId=" + batch.getId());
		runLog.setErrorMessage(ex.getMessage());
		runLog.setStatus(AiRunStatus.FAILED);
		runLog.setStartedAt(now);
		runLog.setCompletedAt(now);
		aiRunLogRepository.save(runLog);
	}

	private AiRunLog createRunLog(DailyReport report) {
		AiRunLog runLog = new AiRunLog();
		runLog.setTenantId(report.getTenantId());
		runLog.setPatientProfileId(report.getPatientProfileId());
		runLog.setProvider(PROVIDER);
		runLog.setModel(OpenClawClient.DEFAULT_MODEL);
		runLog.setStatus(AiRunStatus.STARTED);
		runLog.setStartedAt(Instant.now(clock));
		return runLog;
	}

	private String buildPrompt(String summaryJson) {
		String finalPrompt = promptFinal(summaryJson);
		if (finalPrompt != null && !finalPrompt.isBlank()) {
			return finalPrompt;
		}
		return """
				Gere um relatorio diario educativo de acompanhamento de recuperacao com base em dados reais de Apple Health/Health Auto Export.

				Regras obrigatorias:
				- Use somente o resumo consolidado abaixo.
				- Seja especifico: cite indicadores, direcoes de mudanca e limitacoes quando estiverem presentes no resumo.
				- Compare o dia com os ultimos 3 a 7 dias apenas quando houver historico suficiente.
				- Destaque sono, recuperacao, frequencia cardiaca, HRV, atividade, passos, treino/caminhada e outros indicadores disponiveis.
				- Quando algum indicador importante estiver ausente, diga isso de forma objetiva.
				- Evite frases genericas que poderiam servir para qualquer pessoa.
				- Traga uma conclusao pratica para o dia.
				- Traga de 3 a 5 recomendacoes objetivas para hoje.
				- Traga alertas apenas quando houver sinal concreto nos dados ou no check-in.
				- Nao faca diagnosticos.
				- Nao afirme causalidade clinica.
				- Nao substitua orientacao medica.
				- Escreva em portugues claro, prudente, personalizado e util para acompanhamento de recuperacao.

				Estrutura obrigatoria:
				1. Resumo do dia
				2. Sono e recuperacao
				3. Atividade e carga fisica
				4. Sinais de atencao
				5. Recomendacoes praticas para hoje
				6. Observacao final

				Resumo consolidado:
				%s
				""".formatted(summaryJson);
	}

	private String promptFinal(String summaryJson) {
		try {
			var root = objectMapper.readTree(summaryJson);
			var promptNode = root.get("promptFinal");
			if (promptNode != null && promptNode.isTextual()) {
				return promptNode.asText();
			}
			return null;
		} catch (JacksonException ex) {
			return null;
		}
	}

	private String reportStyle(String summaryJson) {
		try {
			var root = objectMapper.readTree(summaryJson);
			return root.path("preferenciasUsuario").path("reportStyle").asText("UNKNOWN");
		} catch (JacksonException ex) {
			return "UNKNOWN";
		}
	}

	private java.util.List<String> metricsByStatus(String summaryJson, String status) {
		try {
			var root = objectMapper.readTree(summaryJson);
			var metrics = root.path("snapshotNormalizado").path("metricsDetected");
			java.util.List<String> result = new java.util.ArrayList<>();
			if (metrics.isObject()) {
				for (var entry : metrics.properties()) {
					if (status.equals(entry.getValue().path("status").asText())) {
						result.add(entry.getKey());
					}
				}
			}
			return result;
		} catch (JacksonException ex) {
			return java.util.List.of();
		}
	}

	private String fallbackText() {
		return "Nao foi possivel gerar a analise automatica neste momento. Use este relatorio apenas como acompanhamento educativo e procure um profissional de saude em caso de piora, sintomas intensos ou preocupacao.";
	}
}
