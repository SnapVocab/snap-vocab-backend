package vn.ptit.snapvocab.story.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import vn.ptit.snapvocab.story.domain.enumeration.AiProviderType;
import vn.ptit.snapvocab.story.service.LlmProviderAdapter.ResolvedProvider;

class LlmAdapterTest {
	private final ObjectMapper mapper = new ObjectMapper();
	private final AtomicReference<JsonNode> payload = new AtomicReference<>();
	private HttpServer server;

	@AfterEach
	void stopServer() {
		if (server != null) {
			server.stop(0);
		}
	}

	@Test
	void openAiCompatibleUsesConfiguredEndpointAndJsonMode() throws IOException {
		String base = respond("/v1/chat/completions", """
				{"id":"test","model":"model","choices":[{"index":0,"finish_reason":"stop",
				"message":{"role":"assistant","content":"{\\"ok\\":true}"}}]}
				""");
		var provider = new ResolvedProvider("test", AiProviderType.OPENAI_COMPATIBLE, base + "/v1", "test-key", "model", 0.2, 256, 3000);

		assertThat(new OpenAiCompatibleLlmAdapter(mapper).generateJson(provider, "Return JSON", "Check", null))
				.isEqualTo("{\"ok\":true}");
		assertThat(payload.get().at("/response_format/type").asText()).isEqualTo("json_object");
		assertThat(payload.get().at("/messages/0/content").asText()).isEqualTo("Return JSON");
	}

	@Test
	void geminiUsesConfiguredEndpointAndPassesJsonSchema() throws IOException {
		String base = respond("/v1beta/models/example:generateContent", """
				{"modelVersion":"example","candidates":[{"index":0,"finishReason":"STOP","content":{"role":"model","parts":[{"text":"{\\"ok\\":true}"}]}}]}
				""");
		var provider = new ResolvedProvider("test", AiProviderType.GEMINI, base, "test-key", "models/example", 0.2, 256, 3000);

		assertThat(new GeminiLlmAdapter(mapper).generateJson(provider, "Return JSON", "Check", "{\"type\":\"object\"}"))
				.isEqualTo("{\"ok\":true}");
		assertThat(payload.get().at("/generationConfig/responseMimeType").asText()).isEqualTo("application/json");
		assertThat(payload.get().at("/generationConfig/responseJsonSchema/type").asText()).isEqualTo("object");
	}

	private String respond(String path, String response) throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext(path, exchange -> {
			try (exchange) {
				payload.set(mapper.readTree(exchange.getRequestBody()));
				byte[] body = response.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
			}
		});
		server.start();
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}
}
