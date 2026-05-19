package app.recovery.loop.api.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

class OpenClawClientTest {

	@Test
	@SuppressWarnings("unchecked")
	void requestContainsSystemAndUserMessages() {
		OpenClawClient client = new OpenClawClient(
				new OpenClawProperties("http://localhost:11434", "test-key", 1000),
				new ObjectMapper());

		Map<String, Object> request = client.buildRequest("USER MESSAGE");

		assertThat(request).containsEntry("model", "openclaw");
		assertThat(request).containsEntry("temperature", 0.2);
		List<Map<String, String>> messages = (List<Map<String, String>>) request.get("messages");
		assertThat(messages).hasSize(2);
		assertThat(messages.get(0)).containsEntry("role", "system");
		assertThat(messages.get(0).get("content")).contains("Você é um assistente de acompanhamento de recuperação funcional e bem-estar.");
		assertThat(messages.get(1)).containsEntry("role", "user");
		assertThat(messages.get(1)).containsEntry("content", "USER MESSAGE");
	}
}
