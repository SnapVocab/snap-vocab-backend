package vn.ptit.snapvocab.pronunciation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.pronunciation.config.AzureSpeechProperties;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.PhonemeScoreDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.SoundCandidateDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.SyllableDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.WordResultDto;

@Component
@RequiredArgsConstructor
@Slf4j
public class AzureSpeechClient {

	private static final int PCM_16K_BYTES_PER_SEC = 16000 * 2;
	private static final int WAV_HEADER_SIZE = 44;

	private final AzureSpeechProperties properties;
	private final ObjectMapper objectMapper;
	private final HttpClient httpClient;

	public AzureAssessmentResult assess(MultipartFile audioFile, String referenceText) {
		if (properties.getKey() == null || properties.getKey().isBlank()) {
			throw new BadRequestAlertException("Azure Speech subscription key is not configured.");
		}
		if (audioFile == null || audioFile.isEmpty()) {
			throw new BadRequestAlertException("Audio file must not be empty.");
		}
		long maxBytes = Math.max(1L, properties.getMaxAudioMb()) * 1024L * 1024L;
		if (audioFile.getSize() > maxBytes) {
			throw new BadRequestAlertException(
					"Audio file exceeds maximum size of " + properties.getMaxAudioMb() + " MB.");
		}

		byte[] rawBytes;
		try {
			rawBytes = audioFile.getBytes();
		} catch (IOException ex) {
			throw new BadRequestAlertException("Failed to read uploaded audio file.");
		}

		byte[] wavBytes = ensurePcm16kMonoWav(rawBytes, audioFile.getOriginalFilename());
		double durationSec = Math.max(0.0, (wavBytes.length - WAV_HEADER_SIZE) / (double) PCM_16K_BYTES_PER_SEC);
		if (durationSec > properties.getMaxAudioSeconds() + 0.5) {
			throw new BadRequestAlertException(
					"Audio duration exceeds maximum of " + properties.getMaxAudioSeconds() + " seconds.");
		}
		if (wavBytes.length <= WAV_HEADER_SIZE + 640) {
			throw new BadRequestAlertException("Audio recording is too short or silent.");
		}

		String pronHeader = encodePronunciationHeader(referenceText);
		URI uri = buildRequestUri();
		int timeoutMs = Math.max(3000, properties.getTimeoutMs());

		HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(Duration.ofMillis(timeoutMs))
				.header("Ocp-Apim-Subscription-Key", properties.getKey().trim())
				.header("Content-Type", properties.getContentType())
				.header("Accept", "application/json")
				.header("Pronunciation-Assessment", pronHeader)
				.POST(HttpRequest.BodyPublishers.ofByteArray(wavBytes))
				.build();

		HttpResponse<String> response;
		try {
			response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new BadRequestAlertException("Azure Speech request was interrupted.");
		} catch (IOException ex) {
			log.warn("Azure Speech request failed: {}", ex.getMessage());
			throw new BadRequestAlertException("Could not reach Azure Speech service. Please try again.");
		}

		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			log.warn("Azure Speech returned status {} body={}", response.statusCode(), truncate(response.body(), 300));
			throw new BadRequestAlertException(
					"Azure Speech returned status " + response.statusCode() + ". Please try recording again.");
		}

		return parseAzureResponse(response.body(), referenceText);
	}

	private URI buildRequestUri() {
		String base = properties.getEndpoint();
		if (base == null || base.isBlank()) {
			base = "https://eastasia.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1";
		}
		String separator = base.contains("?") ? "&" : "?";
		String lang = URLEncoder.encode(properties.getLanguage(), StandardCharsets.UTF_8);
		String fmt = URLEncoder.encode(properties.getFormat(), StandardCharsets.UTF_8);
		StringBuilder sb = new StringBuilder(base);
		if (!base.contains("language=")) {
			sb.append(separator).append("language=").append(lang);
			separator = "&";
		}
		if (!base.contains("format=")) {
			sb.append(separator).append("format=").append(fmt);
		}
		return URI.create(sb.toString());
	}

	private String encodePronunciationHeader(String referenceText) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("ReferenceText", referenceText);
		payload.put("GradingSystem", "HundredMark");
		payload.put("Granularity", "Phoneme");
		payload.put("Dimension", "Comprehensive");
		payload.put("EnableMiscue", true);
		payload.put("PhonemeAlphabet", "IPA");
		payload.put("NBestPhonemeCount", 5);
		try {
			byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
			return Base64.getEncoder().encodeToString(jsonBytes);
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to serialize Pronunciation-Assessment header", ex);
		}
	}

	private byte[] ensurePcm16kMonoWav(byte[] input, String originalFilename) {
		String ext = extractSafeExtension(originalFilename);
		if (".wav".equals(ext) && isPcm16kMonoWav(input)) {
			return input;
		}
		Path inFile = null;
		Path outFile = null;
		try {
			inFile = Files.createTempFile("pron-in-", ext);
			outFile = Files.createTempFile("pron-out-", ".wav");
			Files.write(inFile, input);

			ProcessBuilder pb = new ProcessBuilder(
					"ffmpeg", "-y",
					"-i", inFile.toAbsolutePath().toString(),
					"-ac", "1",
					"-ar", "16000",
					"-sample_fmt", "s16",
					"-f", "wav",
					outFile.toAbsolutePath().toString()
			);
			pb.redirectErrorStream(true);
			Process proc = pb.start();
			boolean finished = proc.waitFor(12, TimeUnit.SECONDS);
			if (!finished) {
				proc.destroyForcibly();
				throw new BadRequestAlertException("Audio conversion timed out.");
			}
			String ffmpegLog = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			if (proc.exitValue() != 0) {
				log.warn("ffmpeg exit={} output={}", proc.exitValue(), truncate(ffmpegLog, 300));
				throw new BadRequestAlertException("Unsupported or corrupted audio file.");
			}
			return Files.readAllBytes(outFile);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new BadRequestAlertException("Audio conversion was interrupted.");
		} catch (IOException ex) {
			log.warn("ffmpeg invocation failed: {}", ex.getMessage());
			throw new BadRequestAlertException("Audio conversion unavailable on server.");
		} finally {
			deleteQuietly(inFile);
			deleteQuietly(outFile);
		}
	}

	private static boolean isPcm16kMonoWav(byte[] data) {
		if (data.length < WAV_HEADER_SIZE) {
			return false;
		}
		if (data[0] != 'R' || data[1] != 'I' || data[2] != 'F' || data[3] != 'F'
				|| data[8] != 'W' || data[9] != 'A' || data[10] != 'V' || data[11] != 'E'
				|| data[12] != 'f' || data[13] != 'm' || data[14] != 't' || data[15] != ' ') {
			return false;
		}
		ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
		int audioFormat = buf.getShort(20) & 0xFFFF;
		int channels = buf.getShort(22) & 0xFFFF;
		int sampleRate = buf.getInt(24);
		int bitsPerSample = buf.getShort(34) & 0xFFFF;
		return audioFormat == 1 && channels == 1 && sampleRate == 16000 && bitsPerSample == 16;
	}

	private static String extractSafeExtension(String filename) {
		if (filename == null || filename.isBlank()) {
			return ".m4a";
		}
		int dot = filename.lastIndexOf('.');
		if (dot < 0 || dot == filename.length() - 1) {
			return ".m4a";
		}
		String ext = filename.substring(dot).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9.]", "");
		return ext.length() >= 2 && ext.length() <= 6 ? ext : ".m4a";
	}

	private static void deleteQuietly(Path path) {
		if (path != null) {
			try {
				Files.deleteIfExists(path);
			} catch (IOException ignored) {
			}
		}
	}

	AzureAssessmentResult parseAzureResponse(String body, String referenceText) {
		JsonNode root;
		try {
			root = objectMapper.readTree(body);
		} catch (IOException ex) {
			throw new BadRequestAlertException("Invalid JSON returned by Azure Speech.");
		}

		String status = root.path("RecognitionStatus").asText("Unknown");
		String displayText = root.path("DisplayText").asText("");
		Double snr = root.hasNonNull("SNR") ? root.get("SNR").asDouble() : null;

		JsonNode nbestArr = root.path("NBest");
		if (!nbestArr.isArray() || nbestArr.isEmpty()) {
			return new AzureAssessmentResult(status, displayText, referenceText, 0.0, 0.0, 0.0, 0.0,
					"NoMatch".equalsIgnoreCase(status) ? "Omission" : "None", snr, List.of(), List.of(), null, millis(root, "Duration"));
		}

		JsonNode nbest0 = nbestArr.get(0);
		if (displayText.isBlank()) {
			displayText = nbest0.path("Display").asText("");
		}

		double accuracy = readScore(nbest0, "AccuracyScore");
		double fluency = readScore(nbest0, "FluencyScore");
		double completeness = readScore(nbest0, "CompletenessScore");
		double pronScore = readScore(nbest0, "PronScore");

		List<WordResultDto> words = new ArrayList<>();
		List<PhonemeScoreDto> allPhonemes = new ArrayList<>();
		String dominantError = "None";

		JsonNode wordsNode = nbest0.path("Words");
		if (wordsNode.isArray()) {
			for (JsonNode w : wordsNode) {
				String wordText = w.path("Word").asText("");
				int wordAcc = (int) Math.round(readScore(w, "AccuracyScore"));
				String errType = readText(w, "ErrorType", "None");
				if ("None".equals(dominantError) && !"None".equalsIgnoreCase(errType) && !errType.isBlank()) {
					dominantError = errType;
				}
				List<PhonemeScoreDto> wordPhonemes = new ArrayList<>();
				JsonNode phonemesNode = w.path("Phonemes");
				if (phonemesNode.isArray()) {
					for (JsonNode p : phonemesNode) {
						String ipaSymbol = p.path("Phoneme").asText("").trim();
						int pAcc = (int) Math.round(readScore(p, "AccuracyScore"));
						if (!ipaSymbol.isEmpty() && assessmentField(p, "AccuracyScore").isNumber()) {
							PhonemeScoreDto dto = new PhonemeScoreDto(ipaSymbol, clampPercent(pAcc),
									millis(p, "Offset"), millis(p, "Duration"), candidates(p));
							wordPhonemes.add(dto);
							allPhonemes.add(dto);
						}
					}
				}
				words.add(new WordResultDto(wordText, clampPercent(wordAcc), errType, wordPhonemes, syllables(w)));
			}
		}

		return new AzureAssessmentResult(
				status,
				displayText,
				referenceText,
				accuracy,
				fluency,
				completeness,
				pronScore,
				dominantError,
				snr,
				words,
				allPhonemes,
				assessmentField(nbest0, "ProsodyScore").isNumber()
						? clampPercent((int) Math.round(readScore(nbest0, "ProsodyScore"))) : null,
				millis(root, "Duration")
		);
	}

	private static Long millis(JsonNode node, String key) {
		JsonNode ticks = node.path(key);
		return ticks.isNumber() && ticks.asLong() >= 0 ? Math.round(ticks.asDouble() / 10_000) : null;
	}

	private static List<SoundCandidateDto> candidates(JsonNode phone) {
		List<SoundCandidateDto> values = new ArrayList<>();
		for (JsonNode item : assessmentField(phone, "NBestPhonemes")) {
			String symbol = item.path("Phoneme").asText("").trim();
			if (!symbol.isEmpty() && item.path("Score").isNumber()) {
				values.add(new SoundCandidateDto(symbol, clampPercent((int) Math.round(item.get("Score").asDouble()))));
			}
		}
		return values;
	}

	private static List<SyllableDto> syllables(JsonNode word) {
		List<SyllableDto> values = new ArrayList<>();
		for (JsonNode item : word.path("Syllables")) {
			String symbol = item.path("Syllable").asText("").trim();
			if (!symbol.isEmpty() && assessmentField(item, "AccuracyScore").isNumber()) {
				values.add(new SyllableDto(symbol, clampPercent((int) Math.round(readScore(item, "AccuracyScore")))));
			}
		}
		return values;
	}

	private static JsonNode assessmentField(JsonNode node, String field) {
		JsonNode nested = node.path("PronunciationAssessment");
		return nested.hasNonNull(field) ? nested.get(field) : node.path(field);
	}

	private static double readScore(JsonNode node, String field) {
		JsonNode nested = node.path("PronunciationAssessment");
		if (nested.hasNonNull(field)) {
			return nested.get(field).asDouble(0.0);
		}
		if (node.hasNonNull(field)) {
			return node.get(field).asDouble(0.0);
		}
		return 0.0;
	}

	private static String readText(JsonNode node, String field, String fallback) {
		JsonNode nested = node.path("PronunciationAssessment");
		if (nested.hasNonNull(field)) {
			return nested.get(field).asText(fallback);
		}
		if (node.hasNonNull(field)) {
			return node.get(field).asText(fallback);
		}
		return fallback;
	}

	private static int clampPercent(int value) {
		return Math.max(0, Math.min(100, value));
	}

	private static String truncate(String s, int max) {
		if (s == null) {
			return "";
		}
		return s.length() <= max ? s : s.substring(0, max) + "...";
	}

	public record AzureAssessmentResult(
			String recognitionStatus,
			String displayText,
			String referenceText,
			double accuracyScore,
			double fluencyScore,
			double completenessScore,
			double pronScore,
			String errorType,
			Double snr,
			List<WordResultDto> words,
			List<PhonemeScoreDto> phonemes,
			Integer prosodyScore,
			Long durationMs
	) {}
}

