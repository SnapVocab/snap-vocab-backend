package vn.ptit.snapvocab.story.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.security.SecurityUtils;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.story.config.StoryProperties;
import vn.ptit.snapvocab.story.domain.AiStory;
import vn.ptit.snapvocab.story.domain.dto.GenerateStoryRequest;
import vn.ptit.snapvocab.story.domain.dto.StoryDTO;
import vn.ptit.snapvocab.story.domain.dto.StoryListResponse;
import vn.ptit.snapvocab.story.domain.dto.StoryTopicSummaryDTO;
import vn.ptit.snapvocab.story.domain.dto.StoryTopicWordsResponse;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeRequest;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeResponse;
import vn.ptit.snapvocab.story.domain.enumeration.StoryGenre;
import vn.ptit.snapvocab.story.repository.AiStoryRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.repository.TemplateFieldRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/** Tạo truyện AI từ nhóm từ của người học, lưu truyện và chấm bài điền từ. */
@Service
@RequiredArgsConstructor
@Slf4j
public class StoryService {

	private static final BeanOutputConverter<ModelStory> STORY_OUTPUT = new BeanOutputConverter<>(ModelStory.class);
	private static final Pattern MARKUP = Pattern.compile("\\[\\[|\\]\\]|\\*\\*");
	private static final int DEFAULT_TOPIC_AUTO_PICK = 6;

	private final AiStoryRepository storyRepository;
	private final TopicItemAttributeValueRepository topicValueRepository;
	private final TopicItemRepository topicItemRepository;
	private final TemplateFieldRepository templateFieldRepository;
	private final TopicRepository topicRepository;
	private final UserRepository userRepository;
	private final LlmGatewayService llmGatewayService;
	private final StoryProperties storyProperties;
	private final ObjectMapper objectMapper;

	/** Kiểm tra quota, chọn từ, yêu cầu LLM tạo nội dung rồi lưu truyện đã qua kiểm tra. */
	@Transactional
	public StoryDTO generateStory(Long userId, GenerateStoryRequest request) {
		// Kiểm tra quota và topic, rồi gửi các từ đã chọn sang LlmGatewayService để tạo truyện.
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new IllegalArgumentException("User not found"));

		StoryListResponse.QuotaDTO quota = computeQuota(userId);
		if (quota.getRemaining() <= 0) {
			throw new IllegalStateException("You have reached today's AI Story limit (" + quota.getDailyLimit() + "/day).");
		}

		if (request.getTopicId() != null) {
			// Topic đã ẩn chỉ còn cho admin dùng để tạo truyện mới.
			topicRepository.findById(request.getTopicId())
					.filter(topic -> topic.getHiddenAt() != null
							&& !SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN))
					.ifPresent(topic -> {
						throw new ResourceNotFoundException("Topic not found with id: " + topic.getId());
					});
		}
		List<StoryTopicWordsResponse.TopicWordItem> topicWords = request.getTopicId() == null
				? List.of() : extractTopicWordItems(requireSystemTopic(request.getTopicId()));
		List<String> words = resolveTargetWords(request, topicWords);
		int minWords = Math.max(1, storyProperties.getMinWords());
		int maxWords = Math.max(minWords, storyProperties.getMaxWords());
		if (words.size() < minWords) {
			throw new IllegalArgumentException("Please provide at least " + minWords + " vocabulary words.");
		}
		if (words.size() > maxWords) {
			words = new ArrayList<>(words.subList(0, maxWords));
		}

		StoryGenre genre = request.getGenre() != null ? request.getGenre() : StoryGenre.DAILY;

		String systemPrompt = buildSystemPrompt();
		String userPrompt = buildUserPrompt(words, genre);

		final List<String> finalWords = List.copyOf(words);
		LlmGatewayService.ValidatedGeneration<ParsedStory> generation;
		try {
			generation = llmGatewayService.generateAndParse(systemPrompt, userPrompt, STORY_OUTPUT.getJsonSchema(), raw -> parseStoryJson(raw, finalWords));
		} catch (IllegalStateException ex) {
			if (!(ex instanceof InvalidStoryException) && !(ex.getCause() instanceof InvalidStoryException)) {
				throw ex;
			}
			String retryPrompt = userPrompt + "\nThe previous response failed validation. Write a fresh story and verify every exact span and wordId before returning JSON.";
			generation = llmGatewayService.generateAndParse(systemPrompt, retryPrompt, STORY_OUTPUT.getJsonSchema(), raw -> parseStoryJson(raw, finalWords));
		}
		ParsedStory parsed = generation.parsed();
		applyTopicPhonetics(parsed.targetWords(), topicWords);

		AiStory entity = AiStory.builder()
				.user(user)
				.topicId(request.getTopicId())
				.title(parsed.title())
				.genre(genre)
				.providerName(generation.providerName())
				.modelName(generation.modelName())
				.targetWordsJson(toJson(parsed.targetWords()))
				.sentencesJson(toJson(parsed.sentences()))
				.totalBlanks(parsed.totalBlanks())
				.xpAwarded(0)
				.build();

		AiStory saved = storyRepository.save(entity);
		return toDto(saved, parsed.targetWords(), parsed.sentences());
	}

	/** Lấy một trang truyện đã lưu của user. */
	@Transactional(readOnly = true)
	public StoryListResponse listStories(Long userId, int page, int size) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 50);
		Page<AiStory> result = storyRepository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(safePage, safeSize));
		Map<Long, List<StoryTopicWordsResponse.TopicWordItem>> topicWords = new HashMap<>();
		List<StoryDTO> items = result.getContent().stream().map(story -> toDto(story, topicWords)).toList();
		return StoryListResponse.builder()
				.items(items)
				.page(result.getNumber())
				.size(result.getSize())
				.totalElements(result.getTotalElements())
				.totalPages(result.getTotalPages())
				.quota(computeQuota(userId))
				.build();
	}

	/** Đọc một truyện thuộc user hiện tại. */
	@Transactional(readOnly = true)
	public StoryDTO getStory(Long userId, Long id) {
		AiStory story = storyRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new IllegalArgumentException("Story not found"));
		return toDto(story, new HashMap<>());
	}

	/** Đối chiếu các ô đã điền với nội dung truyện và trả kết quả cho user sở hữu truyện. */
	@Transactional
	public SubmitStoryClozeResponse submitCloze(Long userId, Long id, SubmitStoryClozeRequest request) {
		AiStory story = storyRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new IllegalArgumentException("Story not found"));

		List<StoryDTO.StorySentenceDTO> sentences = fromJson(
				story.getSentencesJson(),
				new TypeReference<List<StoryDTO.StorySentenceDTO>>() {}
		);

		Map<Integer, String> expectedByIndex = new LinkedHashMap<>();
		for (StoryDTO.StorySentenceDTO sentence : sentences) {
			if (sentence.getBlanks() == null) {
				continue;
			}
			for (StoryDTO.StoryBlankDTO blank : sentence.getBlanks()) {
				expectedByIndex.put(blank.getBlankIndex(), blank.getAnswer());
			}
		}

		Map<Integer, String> submittedByIndex = new HashMap<>();
		for (SubmitStoryClozeRequest.BlankAnswer ans : request.getAnswers()) {
			submittedByIndex.put(ans.getBlankIndex(), ans.getValue() != null ? ans.getValue().trim() : "");
		}

		List<SubmitStoryClozeResponse.BlankResult> results = new ArrayList<>();
		int correctCount = 0;
		for (Map.Entry<Integer, String> entry : expectedByIndex.entrySet()) {
			int blankIndex = entry.getKey();
			String expected = entry.getValue() != null ? entry.getValue().trim() : "";
			String submitted = submittedByIndex.getOrDefault(blankIndex, "");
			boolean correct = !expected.isEmpty() && expected.equalsIgnoreCase(submitted);
			if (correct) {
				correctCount++;
			}
			results.add(SubmitStoryClozeResponse.BlankResult.builder()
					.blankIndex(blankIndex)
					.submitted(submitted)
					.expected(expected)
					.correct(correct)
					.build());
		}

		int totalBlanks = expectedByIndex.size();
		int accuracy = totalBlanks > 0 ? Math.round((correctCount * 100.0f) / totalBlanks) : 0;
		int earnedTargetXp = accuracy >= 80 ? 30 : accuracy >= 50 ? 20 : 10;
		int previousXp = story.getXpAwarded() != null ? story.getXpAwarded() : 0;
		int xpDelta = Math.max(0, earnedTargetXp - previousXp);

		if (story.getBestScore() == null || accuracy > story.getBestScore()) {
			story.setBestScore(accuracy);
		}
		if (xpDelta > 0) {
			story.setXpAwarded(previousXp + xpDelta);
			User user = userRepository.findById(userId).orElse(null);
			if (user != null) {
				user.setExp(user.getExp() + xpDelta);
				userRepository.save(user);
			}
		}
		if (story.getCompletedAt() == null) {
			story.setCompletedAt(Instant.now());
		}
		storyRepository.save(story);

		return SubmitStoryClozeResponse.builder()
				.storyId(story.getId())
				.correctCount(correctCount)
				.totalBlanks(totalBlanks)
				.accuracyPercent(accuracy)
				.xpAwardedNow(xpDelta)
				.totalXpAwarded(story.getXpAwarded())
				.bestScore(story.getBestScore() != null ? story.getBestScore() : accuracy)
				.results(results)
				.build();
	}

	/** Xóa truyện mà user sở hữu. */
	@Transactional
	public void deleteStory(Long userId, Long id) {
		AiStory story = storyRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new IllegalArgumentException("Story not found"));
		storyRepository.delete(story);
	}

	private StoryListResponse.QuotaDTO computeQuota(Long userId) {
		ZoneId zone = ZoneId.of(storyProperties.getZone());
		LocalDate today = LocalDate.now(zone);
		Instant start = today.atStartOfDay(zone).toInstant();
		Instant end = today.plusDays(1).atStartOfDay(zone).toInstant();
		int used = (int) storyRepository.countByUserIdAndCreatedAtBetween(userId, start, end);
		int limit = Math.max(1, storyProperties.getQuotaPerDay());
		return StoryListResponse.QuotaDTO.builder()
				.usedToday(used)
				.dailyLimit(limit)
				.remaining(Math.max(0, limit - used))
				.minWords(storyProperties.getMinWords())
				.maxWords(storyProperties.getMaxWords())
				.build();
	}

	/** Lấy chủ đề hệ thống để user chọn nguồn từ khi tạo truyện. */
	@Transactional(readOnly = true)
	public List<StoryTopicSummaryDTO> listSystemTopics() {
		List<Topic> systemTopics = topicRepository.findAllSystemTopics();
		if (systemTopics.isEmpty()) {
			return List.of();
		}

		List<Long> allIds = systemTopics.stream().map(Topic::getId).toList();
		Map<Long, Long> directCounts = new HashMap<>();
		for (TopicItemRepository.TopicWordCount row : topicItemRepository.countByTopicIds(allIds)) {
			directCounts.put(row.getTopicId(), row.getTotal() != null ? row.getTotal() : 0L);
		}

		Map<Long, List<Long>> childrenByParent = new HashMap<>();
		for (Topic t : systemTopics) {
			if (t.getParent() != null && t.getParent().getId() != null) {
				childrenByParent.computeIfAbsent(t.getParent().getId(), k -> new ArrayList<>()).add(t.getId());
			}
		}

		int minWords = Math.max(1, storyProperties.getMinWords());
		Map<Long, Long> totalCountMemo = new HashMap<>();
		List<StoryTopicSummaryDTO> result = new ArrayList<>();

		for (Topic t : systemTopics) {
			long count = computeRecursiveWordCount(t.getId(), directCounts, childrenByParent, totalCountMemo, new HashSet<>());
			if (count < minWords) {
				continue;
			}
			result.add(StoryTopicSummaryDTO.builder()
					.id(t.getId())
					.name(t.getName())
					.translation(t.getTranslation())
					.collectionId(t.getCollection().getId())
					.collectionName(t.getCollection().getName())
					.parentId(t.getParent() != null ? t.getParent().getId() : null)
					.parentName(t.getParent() != null ? t.getParent().getName() : null)
					.wordCount((int) Math.min(Integer.MAX_VALUE, count))
					.build());
		}

		return result;
	}

	/** Lấy các từ có thể dùng để tạo truyện từ một topic hệ thống. */
	@Transactional(readOnly = true)
	public StoryTopicWordsResponse getSystemTopicWords(Long topicId) {
		Topic topic = requireSystemTopic(topicId);
		List<StoryTopicWordsResponse.TopicWordItem> words = extractTopicWordItems(topic);
		return StoryTopicWordsResponse.builder()
				.topicId(topic.getId())
				.topicName(topic.getName())
				.topicTranslation(topic.getTranslation())
				.words(words)
				.build();
	}

	private long computeRecursiveWordCount(
			Long topicId,
			Map<Long, Long> directCounts,
			Map<Long, List<Long>> childrenByParent,
			Map<Long, Long> memo,
			Set<Long> visiting
	) {
		if (memo.containsKey(topicId)) {
			return memo.get(topicId);
		}
		if (!visiting.add(topicId)) {
			return 0L;
		}
		long sum = directCounts.getOrDefault(topicId, 0L);
		for (Long childId : childrenByParent.getOrDefault(topicId, List.of())) {
			sum += computeRecursiveWordCount(childId, directCounts, childrenByParent, memo, visiting);
		}
		visiting.remove(topicId);
		memo.put(topicId, sum);
		return sum;
	}

	private Topic requireSystemTopic(Long topicId) {
		Topic topic = topicRepository.findById(topicId)
				.orElseThrow(() -> new IllegalArgumentException("System topic not found"));
		if (topic.getCollection() == null || topic.getCollection().getType() != CollectionType.SYSTEM) {
			throw new IllegalArgumentException("Only curated system topics are supported for AI Stories");
		}
		return topic;
	}

	private List<StoryTopicWordsResponse.TopicWordItem> extractTopicWordItems(Topic rootTopic) {
		List<Topic> topicTree = new ArrayList<>();
		collectTopics(rootTopic, topicTree);
		if (topicTree.isEmpty()) {
			return List.of();
		}

		Set<Long> targetAttrIds = new HashSet<>();
		Set<Long> translationAttrIds = new HashSet<>();
		Set<Long> phoneticAttrIds = new HashSet<>();
		Set<Long> visitedTemplateIds = new HashSet<>();

		for (Topic t : topicTree) {
			if (t.getActiveTemplate() == null || t.getActiveTemplate().getId() == null) {
				continue;
			}
			Long templateId = t.getActiveTemplate().getId();
			if (!visitedTemplateIds.add(templateId)) {
				continue;
			}
			for (TemplateField f : templateFieldRepository.findByTemplateId(templateId)) {
				if (f.getSchemaAttribute() == null || f.getSchemaAttribute().getId() == null) {
					continue;
				}
				if (f.getSemanticRole() == SemanticRole.TARGET_WORD) {
					targetAttrIds.add(f.getSchemaAttribute().getId());
				} else if (f.getSemanticRole() == SemanticRole.NATIVE_TRANSLATION) {
					translationAttrIds.add(f.getSchemaAttribute().getId());
				} else if (f.getSemanticRole() == SemanticRole.PHONETIC) {
					phoneticAttrIds.add(f.getSchemaAttribute().getId());
				}
			}
		}

		List<Long> topicIds = topicTree.stream().map(Topic::getId).toList();
		List<Object[]> flatRows = topicValueRepository.findFlatValuesByTopicIds(topicIds);

		Map<Long, String> primaryWordByItem = new LinkedHashMap<>();
		Map<Long, String> fallbackWordByItem = new LinkedHashMap<>();
		Map<Long, Set<String>> translations = new LinkedHashMap<>();
		Map<Long, String> translationByItem = new LinkedHashMap<>();
		Map<Long, String> phoneticByItem = new HashMap<>();
		Map<Long, String> fallbackPhoneticByItem = new HashMap<>();

		for (Object[] row : flatRows) {
			Long itemId = (Long) row[0];
			Long attrId = (Long) row[1];
			String attrName = row[2] != null ? ((String) row[2]).toLowerCase(Locale.ROOT) : "";
			String val = row[3] != null ? ((String) row[3]).trim() : "";
			if (val.isEmpty()) {
				continue;
			}

			if (targetAttrIds.contains(attrId)) {
				primaryWordByItem.putIfAbsent(itemId, val);
			} else if (translationAttrIds.contains(attrId)) {
				translations.computeIfAbsent(itemId, id -> new java.util.LinkedHashSet<>()).add(val);
			} else if (phoneticAttrIds.contains(attrId)) {
				phoneticByItem.putIfAbsent(itemId, val);
				continue;
			} else if (attrName.equals("ipa") || attrName.contains("phonetic") || attrName.contains("phiên âm")) {
				fallbackPhoneticByItem.putIfAbsent(itemId, val);
				continue;
			} else {
				if (!primaryWordByItem.containsKey(itemId)
						&& (attrName.equals("word") || attrName.contains("word") || attrName.contains("term")
						|| attrName.contains("vocab") || attrName.contains("front"))) {
					primaryWordByItem.put(itemId, val);
				} else if (!translationByItem.containsKey(itemId)
						&& (attrName.contains("translation") || attrName.contains("meaning")
						|| attrName.contains("vietnamese") || attrName.equals("vi") || attrName.contains("back"))) {
					translationByItem.put(itemId, val);
				}
			}
			fallbackWordByItem.putIfAbsent(itemId, val);
		}

		List<StoryTopicWordsResponse.TopicWordItem> items = new ArrayList<>();
		Set<String> seenWords = new HashSet<>();
		for (Long itemId : fallbackWordByItem.keySet()) {
			String rawWord = primaryWordByItem.getOrDefault(itemId, fallbackWordByItem.get(itemId));
			if (rawWord == null) {
				continue;
			}
			String cleaned = rawWord.trim().replaceAll("\\s+", " ");
			if (cleaned.isEmpty() || cleaned.length() > 60) {
				continue;
			}
			String key = cleaned.toLowerCase(Locale.ROOT);
			if (!seenWords.add(key)) {
				continue;
			}
			items.add(StoryTopicWordsResponse.TopicWordItem.builder()
					.itemId(itemId)
					.word(cleaned)
					.translation(translations.containsKey(itemId) ? String.join("; ", translations.get(itemId))
						: translationByItem.getOrDefault(itemId, ""))
					.phonetic(phoneticByItem.getOrDefault(itemId, fallbackPhoneticByItem.getOrDefault(itemId, "")))
					.build());
		}

		return items;
	}

	private List<String> resolveTargetWords(GenerateStoryRequest request, List<StoryTopicWordsResponse.TopicWordItem> topicWords) {
		Map<String, String> deduped = new LinkedHashMap<>();

		if (request.getWords() != null) {
			for (String raw : request.getWords()) {
				addWord(deduped, raw);
			}
		}

		if (deduped.isEmpty() && !topicWords.isEmpty()) {
			int desiredCount = request.getWordCount() != null
					? Math.min(storyProperties.getMaxWords(), Math.max(storyProperties.getMinWords(), request.getWordCount()))
					: DEFAULT_TOPIC_AUTO_PICK;

			List<StoryTopicWordsResponse.TopicWordItem> topicItems = new ArrayList<>(topicWords);
			Collections.shuffle(topicItems);
			for (StoryTopicWordsResponse.TopicWordItem item : topicItems) {
				addWord(deduped, item.getWord());
				if (deduped.size() >= desiredCount) {
					break;
				}
			}
		}

		return new ArrayList<>(deduped.values());
	}

	private void collectTopics(Topic topic, List<Topic> acc) {
		if (topic == null || topic.getId() == null || acc.size() >= 100) {
			return;
		}
		acc.add(topic);
		if (topic.getChildren() != null) {
			for (Topic child : topic.getChildren()) {
				collectTopics(child, acc);
			}
		}
	}

	private void addWord(Map<String, String> deduped, String raw) {
		if (raw == null) {
			return;
		}
		String cleaned = raw.trim().replaceAll("\\s+", " ");
		if (cleaned.isEmpty() || cleaned.length() > 60) {
			return;
		}
		String key = cleaned.toLowerCase(Locale.ROOT);
		deduped.putIfAbsent(key, cleaned);
	}

	private String buildSystemPrompt() {
		return """
				You write "Truyện Chêm" stories for Vietnamese learners of English.
				First write a coherent short story in natural Vietnamese with full diacritics. Put complete Vietnamese sentences in text, including every subject, verb, and object needed. Do not insert English vocabulary, blanks, or markup in text.
				Then annotate each selected wordId exactly once across the story. For each annotation, copy the full Vietnamese expression that conveys its meaning into span, verbatim from the same sentence, without surrounding punctuation. Choose a span that occurs exactly once in that sentence. Spans must not overlap. Use an empty annotations array for sentences with no target words.
				For each entry in targetWords, provide its wordId, the Vietnamese meaning used in context and the English part of speech. For English dictionary placeholders such as sth or sb, use a concrete object or person in the Vietnamese story.
				Always return strictly valid JSON with NO markdown fences and NO extra text.
				""";
	}

	private String buildUserPrompt(List<String> words, StoryGenre genre) {
		List<Map<String, Object>> selected = new ArrayList<>();
		for (int index = 0; index < words.size(); index++) {
			selected.add(Map.of("wordId", index + 1, "word", words.get(index)));
		}
		int minSentences = Math.max(5, Math.min(9, (int) Math.ceil(words.size() * 0.55) + 2));
		int maxSentences = minSentences + 2;

		return """
				Create a Vietnamese-English "Truyện Chêm" story:
				- Setting / Vibe: %s
				- Selected vocabulary (use every wordId exactly once in annotations): %s
				- Length: %d to %d concise Vietnamese sentences across 2-3 paragraphs (2-3 target words may naturally share one sentence).

				Return strictly valid JSON with this structure. The example sentence illustrates wordId 1 if it were trolley; use the actual wordIds and words supplied above.
				{
				  "title": "Tựa truyện tiếng Việt ngắn gọn, cuốn hút",
				  "targetWords": [
				    {"wordId": 1, "meaning": "nghĩa tiếng Việt trong câu", "partOfSpeech": "n./v./adj./adv."}
				  ],
				  "sentences": [
				    {"paragraph": 1, "text": "Bảo đẩy một chiếc xe đẩy đầy bánh kẹo.", "annotations": [{"wordId": 1, "span": "chiếc xe đẩy"}]}
				  ]
				}
				""".formatted(genre.name(), toJson(selected), minSentences, maxSentences);
	}

	private ParsedStory parseStoryJson(String rawContent, List<String> selectedWords) {
		ModelStory story;
		try {
			story = STORY_OUTPUT.convert(rawContent);
		} catch (RuntimeException ex) {
			log.warn("Model returned malformed story JSON");
			throw new InvalidStoryException("AI returned malformed story JSON", ex);
		}
		try {
			if (story == null || story.sentences() == null || story.sentences().isEmpty()) {
				throw new IllegalStateException("AI model returned a story with no sentences");
			}
			String title = trimmed(story.title());
			if (title.isEmpty()) {
				title = "Truyện Chêm Từ Vựng";
			}
			if (title.length() > 180) {
				title = title.substring(0, 180);
			}

			Map<Integer, ModelWord> wordDetails = new HashMap<>();
			if (story.targetWords() != null) {
				for (ModelWord word : story.targetWords()) {
					if (word != null) {
						wordDetails.putIfAbsent(word.wordId(), word);
					}
				}
			}
			List<StoryDTO.TargetWordDTO> targetWords = new ArrayList<>();
			for (int index = 0; index < selectedWords.size(); index++) {
				ModelWord detail = wordDetails.getOrDefault(index + 1, new ModelWord(index + 1, "", ""));
				targetWords.add(StoryDTO.TargetWordDTO.builder()
						.word(selectedWords.get(index))
						.meaning(trimmed(detail.meaning()))
						.partOfSpeech(trimmed(detail.partOfSpeech()))
						.build());
			}

			List<StoryDTO.StorySentenceDTO> sentences = new ArrayList<>();
			Set<Integer> usedWordIds = new HashSet<>();
			int blankCounter = 0;
			for (ModelSentence line : story.sentences()) {
				String sentence = line == null ? "" : trimmed(line.text());
				if (sentence.isEmpty() || MARKUP.matcher(sentence).find()) {
					throw new IllegalStateException("AI model returned invalid Vietnamese sentence text");
				}
				List<StoryDTO.StoryBlankDTO> blanks = new ArrayList<>();
				StringBuilder sentenceText = new StringBuilder();
				int cursor = 0;
				for (StoryAnnotation annotation : parseAnnotations(line.annotations(), sentence, selectedWords, usedWordIds)) {
					String word = annotation.word();
					sentenceText.append(sentence, cursor, annotation.end()).append(" ([[").append(word).append("]])");
					cursor = annotation.end();
					blanks.add(StoryDTO.StoryBlankDTO.builder()
							.blankIndex(++blankCounter)
							.answer(word)
							.displayWord(word)
							.build());
				}
				sentenceText.append(sentence, cursor, sentence.length());

				sentences.add(StoryDTO.StorySentenceDTO.builder()
						.index(sentences.size() + 1)
						.paragraph(Math.max(1, line.paragraph()))
						.text(sentenceText.toString())
						.blanks(blanks)
						.build());
			}

			if (usedWordIds.size() != selectedWords.size()) {
				throw new IllegalStateException("AI model omitted target words");
			}

			return new ParsedStory(title, targetWords, sentences, blankCounter);
		} catch (IllegalStateException ex) {
			log.warn("Failed to parse LLM story JSON: {}", ex.getMessage());
			throw new InvalidStoryException(ex.getMessage(), ex);
		}
	}

	private List<StoryAnnotation> parseAnnotations(List<ModelAnnotation> annotations, String sentence, List<String> selectedWords,
			Set<Integer> usedWordIds) {
		if (annotations == null) {
			throw new IllegalStateException("AI model omitted a sentence's annotations array");
		}
		Map<Integer, StoryAnnotation> byStart = new TreeMap<>();
		for (ModelAnnotation annotation : annotations) {
			int wordId = annotation == null ? 0 : annotation.wordId();
			if (wordId < 1 || wordId > selectedWords.size()) {
				throw new IllegalStateException("AI model annotated an unselected wordId");
			}
			if (!usedWordIds.add(wordId)) {
				throw new IllegalStateException("AI model repeated wordId " + wordId);
			}
			String span = annotation.span();
			if (span == null || !span.equals(span.strip()) || span.codePoints().noneMatch(Character::isLetter)) {
				throw new IllegalStateException("AI model returned an invalid span for wordId " + wordId);
			}
			Matcher matcher = Pattern.compile("(?<![\\p{L}\\p{M}\\p{N}])" + Pattern.quote(span)
					+ "(?![\\p{L}\\p{M}\\p{N}])").matcher(sentence);
			if (!matcher.find()) {
				throw new IllegalStateException("AI model span is absent from its sentence for wordId " + wordId);
			}
			int start = matcher.start();
			int end = matcher.end();
			if (matcher.find(start + 1)) {
				throw new IllegalStateException("AI model span is ambiguous for wordId " + wordId);
			}
			if (byStart.putIfAbsent(start, new StoryAnnotation(end, selectedWords.get(wordId - 1))) != null) {
				throw new IllegalStateException("AI model returned overlapping spans");
			}
		}

		int previousEnd = 0;
		for (Map.Entry<Integer, StoryAnnotation> entry : byStart.entrySet()) {
			if (entry.getKey() < previousEnd) {
				throw new IllegalStateException("AI model returned overlapping spans");
			}
			previousEnd = entry.getValue().end();
		}
		return new ArrayList<>(byStart.values());
	}

	private record StoryAnnotation(int end, String word) {}

	private static class InvalidStoryException extends IllegalStateException {
		InvalidStoryException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	private static String trimmed(String value) {
		return value == null ? "" : value.trim();
	}

	private record ModelStory(
			@JsonProperty(required = true) String title,
			@JsonProperty(required = true) List<ModelWord> targetWords,
			@JsonProperty(required = true) List<ModelSentence> sentences) {}

	private record ModelWord(
			@JsonProperty(required = true) int wordId,
			@JsonProperty(required = true) String meaning,
			@JsonProperty(required = true) String partOfSpeech) {}

	private record ModelSentence(
			@JsonProperty(required = true) int paragraph,
			@JsonProperty(required = true) String text,
			@JsonProperty(required = true) List<ModelAnnotation> annotations) {}

	private record ModelAnnotation(
			@JsonProperty(required = true) int wordId,
			@JsonProperty(required = true) String span) {}

	private StoryDTO toDto(AiStory story, Map<Long, List<StoryTopicWordsResponse.TopicWordItem>> topicWordsById) {
		List<StoryDTO.TargetWordDTO> targetWords = fromJson(
				story.getTargetWordsJson(),
				new TypeReference<List<StoryDTO.TargetWordDTO>>() {}
		);
		List<StoryDTO.StorySentenceDTO> sentences = fromJson(
				story.getSentencesJson(),
				new TypeReference<List<StoryDTO.StorySentenceDTO>>() {}
		);
		List<StoryTopicWordsResponse.TopicWordItem> topicWords = story.getTopicId() == null || targetWords.isEmpty()
				? List.of() : topicWordsById.computeIfAbsent(story.getTopicId(), id -> topicRepository.findById(id)
						.filter(topic -> topic.getHiddenAt() == null && topic.getCollection() != null
								&& topic.getCollection().getType() == CollectionType.SYSTEM)
						.map(this::extractTopicWordItems).orElse(List.of()));
		applyTopicPhonetics(targetWords, topicWords);
		return toDto(story, targetWords, sentences);
	}

	private void applyTopicPhonetics(List<StoryDTO.TargetWordDTO> words, List<StoryTopicWordsResponse.TopicWordItem> topicWords) {
		Map<String, String> byWord = new HashMap<>();
		for (StoryTopicWordsResponse.TopicWordItem item : topicWords) {
			byWord.put(item.getWord().toLowerCase(Locale.ROOT), item.getPhonetic());
		}
		for (StoryDTO.TargetWordDTO word : words) {
			word.setPhonetic(byWord.getOrDefault(trimmed(word.getWord()).toLowerCase(Locale.ROOT), ""));
		}
	}

	private StoryDTO toDto(
			AiStory story,
			List<StoryDTO.TargetWordDTO> targetWords,
			List<StoryDTO.StorySentenceDTO> sentences
	) {
		return StoryDTO.builder()
				.id(story.getId())
				.topicId(story.getTopicId())
				.title(story.getTitle())
				.genre(story.getGenre())
				.providerName(story.getProviderName())
				.modelName(story.getModelName())
				.targetWords(targetWords)
				.sentences(sentences)
				.totalBlanks(story.getTotalBlanks() != null ? story.getTotalBlanks() : 0)
				.bestScore(story.getBestScore())
				.xpAwarded(story.getXpAwarded() != null ? story.getXpAwarded() : 0)
				.completedAt(story.getCompletedAt())
				.createdAt(story.getCreatedAt())
				.build();
	}

	private String toJson(Object obj) {
		try {
			return objectMapper.writeValueAsString(obj);
		} catch (Exception ex) {
			throw new IllegalStateException("Failed to serialize story JSON", ex);
		}
	}

	private <T> List<T> fromJson(String json, TypeReference<List<T>> typeRef) {
		if (json == null || json.isBlank()) {
			return Collections.emptyList();
		}
		try {
			return objectMapper.readValue(json, typeRef);
		} catch (Exception ex) {
			log.warn("Failed to deserialize story JSON: {}", ex.getMessage());
			return Collections.emptyList();
		}
	}

	private record ParsedStory(
			String title,
			List<StoryDTO.TargetWordDTO> targetWords,
			List<StoryDTO.StorySentenceDTO> sentences,
			int totalBlanks
	) {}
}
