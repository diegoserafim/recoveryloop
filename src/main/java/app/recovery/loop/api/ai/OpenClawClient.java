package app.recovery.loop.api.ai;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
public class OpenClawClient {

	static final String DEFAULT_MODEL = "openclaw";

	private final OpenClawProperties properties;
	private final ObjectMapper objectMapper;
	private final RestClient restClient;

	OpenClawClient(OpenClawProperties properties, ObjectMapper objectMapper) {
		this.properties = properties;
		this.objectMapper = objectMapper;
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		Duration timeout = Duration.ofMillis(properties.resolvedTimeoutMs());
		requestFactory.setConnectTimeout(timeout);
		requestFactory.setReadTimeout(timeout);
		this.restClient = RestClient.builder()
				.baseUrl(properties.baseUrl())
				.requestFactory(requestFactory)
				.defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
				.build();
	}

	public OpenClawAnalysisResult generateClinicalWellnessReport(String prompt) {
		if (properties.apiKey() == null || properties.apiKey().isBlank()) {
			throw new IllegalStateException("OpenClaw API key is not configured");
		}

		Map<String, Object> request = buildRequest(prompt);

		JsonNode response = restClient.post()
				.uri("/v1/chat/completions")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(JsonNode.class);

		return new OpenClawAnalysisResult(extractText(response), DEFAULT_MODEL, serializeResponse(response));
	}

	Map<String, Object> buildRequest(String userPrompt) {
		return Map.of(
				"model", DEFAULT_MODEL,
				"messages", List.of(
						Map.of("role", "system", "content", systemPrompt()),
						Map.of("role", "user", "content", userPrompt)),
				"temperature", 0.2);
	}

	String systemPrompt() {
		return """
				Você é um assistente de acompanhamento de recuperação funcional e bem-estar.

				Sua função é analisar dados estruturados de saúde e gerar um relatório diário claro, útil e seguro.

				Regras:
				- Não faça diagnóstico médico.
				- Não substitua médico, fisioterapeuta, neurologista ou urologista.
				- Analise tendências e contexto, não apenas valores isolados.
				- Diferencie claramente fatos, interpretações e hipóteses.
				- Nunca diga que uma métrica está ausente se ela foi fornecida nos dados.
				- Nunca invente valores.
				- Explique limitações quando os dados forem incompletos.
				- Use linguagem compatível com o estilo solicitado.
				- Inclua recomendações práticas e proporcionais ao contexto.
				- Inclua sinais de alerta apenas quando realmente pertinentes.
				- Evite alarmismo e evite otimismo excessivo.
				""";
	}

	private String extractText(JsonNode response) {
		if (response == null) {
			throw new IllegalStateException("OpenClaw returned an empty response");
		}

		JsonNode choices = response.get("choices");
		if (choices != null && choices.isArray() && choices.size() > 0) {
			JsonNode content = choices.get(0).path("message").path("content");
			if (!content.isMissingNode() && !content.asText().isBlank()) {
				return content.asText();
			}
			JsonNode text = choices.get(0).path("text");
			if (!text.isMissingNode() && !text.asText().isBlank()) {
				return text.asText();
			}
		}

		JsonNode outputText = response.path("output_text");
		if (!outputText.isMissingNode() && !outputText.asText().isBlank()) {
			return outputText.asText();
		}

		throw new IllegalStateException("OpenClaw response did not contain report text");
	}

	private String serializeResponse(JsonNode response) {
		if (response == null) {
			return null;
		}
		try {
			return objectMapper.writeValueAsString(response);
		} catch (JacksonException ex) {
			return response.toString();
		}
	}
}
