package vn.ptit.snapvocab.story.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.story.domain.dto.AiModelOptionDTO;
import vn.ptit.snapvocab.story.domain.enumeration.AiProviderType;

@Component
@RequiredArgsConstructor
public class GeminiLlmAdapter implements LlmProviderAdapter {

	private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
	private final ObjectMapper objectMapper;
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.build();

	@Override
	public boolean supports(AiProviderType type) {
		return type == AiProviderType.GEMINI;
	}

	@Override
	public String generateJson(ResolvedProvider provider, String systemPrompt, String userPrompt, String jsonSchema) {
		var httpOptions = HttpOptions.builder().baseUrl(normalizeBaseUrl(provider.baseUrl()))
				.apiVersion("v1beta").timeout(provider.timeoutMs()).build();
		try (Client client = Client.builder().apiKey(provider.apiKey()).vertexAI(false).httpOptions(httpOptions).build()) {
			var options = GoogleGenAiChatOptions.builder()
					.model(provider.modelName().replaceFirst("^models/", ""))
					.temperature(provider.temperature()).maxOutputTokens(provider.maxTokens())
					.responseMimeType("application/json");
			if (jsonSchema != null) {
				options.outputSchema(jsonSchema);
			}
			var model = GoogleGenAiChatModel.builder().genAiClient(client).defaultOptions(options.build())
					.retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
			String content = model.call(new SystemMessage(systemPrompt), new UserMessage(userPrompt));
			if (content == null || content.isBlank()) {
				throw new IllegalStateException("Gemini returned empty content");
			}
			return content;
		}
	}

	@Override
	public List<AiModelOptionDTO> fetchModels(ResolvedProvider provider) {
		String base = normalizeBaseUrl(provider.baseUrl());
		String url = base + "/v1beta/models?pageSize=100&key=" + provider.apiKey();

		try {
			HttpRequest request = HttpRequest.newBuilder()
					.uri(URI.create(url))
					.timeout(Duration.ofSeconds(12))
					.GET()
					.build();

			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new IllegalStateException("Gemini models HTTP " + response.statusCode() + ": " + truncate(response.body()));
			}

			JsonNode modelsNode = objectMapper.readTree(response.body()).path("models");
			List<AiModelOptionDTO> result = new ArrayList<>();
			if (modelsNode.isArray()) {
				for (JsonNode m : modelsNode) {
					boolean supportsGenerate = false;
					JsonNode methods = m.path("supportedGenerationMethods");
					if (methods.isArray()) {
						for (JsonNode method : methods) {
							if ("generateContent".equals(method.asText())) {
								supportsGenerate = true;
								break;
							}
						}
					}
					if (!supportsGenerate) {
						continue;
					}
					String rawName = m.path("name").asText("");
					String id = rawName.startsWith("models/") ? rawName.substring("models/".length()) : rawName;
					if (id.isBlank()) {
						continue;
					}
					String displayName = m.path("displayName").asText(id);
					result.add(AiModelOptionDTO.builder().id(id).displayName(displayName).build());
				}
			}
			result.sort(Comparator.comparing(AiModelOptionDTO::getId));
			return result;
		} catch (RuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new IllegalStateException("Failed to fetch Gemini models: " + e.getMessage(), e);
		}
	}

	private String normalizeBaseUrl(String baseUrl) {
		String b = (baseUrl == null || baseUrl.isBlank()) ? DEFAULT_BASE_URL : baseUrl.trim();
		while (b.endsWith("/")) {
			b = b.substring(0, b.length() - 1);
		}
		return b;
	}

	private String truncate(String s) {
		if (s == null) return "";
		return s.length() > 300 ? s.substring(0, 300) + "..." : s;
	}
}

