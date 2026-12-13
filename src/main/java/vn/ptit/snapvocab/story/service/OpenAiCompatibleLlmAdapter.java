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
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.model.NoopApiKey;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.openai.api.ResponseFormat;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.story.domain.dto.AiModelOptionDTO;
import vn.ptit.snapvocab.story.domain.enumeration.AiProviderType;

@Component
@RequiredArgsConstructor
public class OpenAiCompatibleLlmAdapter implements LlmProviderAdapter {

	private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
	private final ObjectMapper objectMapper;
	private final HttpClient httpClient = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.build();

	@Override
	public boolean supports(AiProviderType type) {
		return type == AiProviderType.OPENAI_COMPATIBLE;
	}

	@Override
	public String generateJson(ResolvedProvider provider, String systemPrompt, String userPrompt, String jsonSchema) {
		String base = normalizeBaseUrl(provider.baseUrl());
		var factory = new JdkClientHttpRequestFactory(httpClient);
		factory.setReadTimeout(Duration.ofMillis(provider.timeoutMs()));
		var api = OpenAiApi.builder().baseUrl(base).completionsPath("/chat/completions")
				.restClientBuilder(RestClient.builder().requestFactory(factory));
		if (provider.apiKey() == null || provider.apiKey().isBlank()) {
			api.apiKey(new NoopApiKey());
		} else {
			api.apiKey(provider.apiKey().trim());
		}

		var options = OpenAiChatOptions.builder().model(provider.modelName())
				.temperature(provider.temperature()).maxTokens(provider.maxTokens());
		boolean groqGptOss = "api.groq.com".equalsIgnoreCase(URI.create(base).getHost())
				&& provider.modelName().startsWith("openai/gpt-oss");
		if (groqGptOss) {
			options.reasoningEffort("low");
		}
		var format = ResponseFormat.builder().type(ResponseFormat.Type.JSON_OBJECT);
		if (groqGptOss && jsonSchema != null) {
			format.type(ResponseFormat.Type.JSON_SCHEMA).jsonSchema(ResponseFormat.JsonSchema.builder()
					.name("vocabulary_story").strict(true).schema(jsonSchema).build());
		}
		var model = OpenAiChatModel.builder().openAiApi(api.build())
				.defaultOptions(options.responseFormat(format.build()).build())
				.retryTemplate(RetryTemplate.builder().maxAttempts(1).build()).build();
		String content = model.call(new SystemMessage(systemPrompt), new UserMessage(userPrompt));
		if (content == null || content.isBlank()) {
			throw new IllegalStateException("OpenAI-compatible provider returned empty content");
		}
		return content;
	}

	@Override
	public List<AiModelOptionDTO> fetchModels(ResolvedProvider provider) {
		String base = normalizeBaseUrl(provider.baseUrl());
		String url = base + "/models";

		try {
			HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
					.uri(URI.create(url))
					.timeout(Duration.ofSeconds(12))
					.header("Accept", "application/json")
					.GET();

			if (provider.apiKey() != null && !provider.apiKey().isBlank()) {
				reqBuilder.header("Authorization", "Bearer " + provider.apiKey().trim());
			}

			HttpResponse<String> response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new IllegalStateException("Models HTTP " + response.statusCode() + ": " + truncate(response.body()));
			}

			JsonNode root = objectMapper.readTree(response.body());
			JsonNode dataNode = root.path("data");
			List<AiModelOptionDTO> result = new ArrayList<>();
			if (dataNode.isArray()) {
				for (JsonNode m : dataNode) {
					String id = m.path("id").asText("").trim();
					if (id.isBlank()) {
						continue;
					}
					String displayName = m.path("name").asText("").trim();
					if (displayName.isBlank()) {
						displayName = m.path("owned_by").asText("").trim();
						displayName = displayName.isBlank() ? id : id + " (" + displayName + ")";
					}
					result.add(AiModelOptionDTO.builder().id(id).displayName(displayName).build());
				}
			}
			result.sort(Comparator.comparing(AiModelOptionDTO::getId));
			return result;
		} catch (RuntimeException e) {
			throw e;
		} catch (Exception e) {
			throw new IllegalStateException("Failed to fetch models: " + e.getMessage(), e);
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

