package vn.ptit.snapvocab.pronunciation.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.ptit.snapvocab.common.constant.CacheConstants;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.service.MissionFacts;
import vn.ptit.snapvocab.mission.service.MissionTracker;
import vn.ptit.snapvocab.progress.domain.enumeration.LearningEventType;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.pronunciation.config.AzureSpeechProperties;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLesson;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLessonItem;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationUnit;
import vn.ptit.snapvocab.pronunciation.domain.UserPronunciationAttempt;
import vn.ptit.snapvocab.pronunciation.domain.UserPronunciationPhonemeStat;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.CurriculumResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.DailyFocusResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.DailyWordDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonItemDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonItemsPageResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonSetDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonSetsResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonSummaryDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.PhonemeScoreDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.PronunciationAssessResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.UnitDto;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.WeakPhonemeDto;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonItemRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationUnitRepository;
import vn.ptit.snapvocab.pronunciation.repository.UserPronunciationAttemptRepository;
import vn.ptit.snapvocab.pronunciation.repository.UserPronunciationPhonemeStatRepository;
import vn.ptit.snapvocab.pronunciation.service.AzureSpeechClient.AzureAssessmentResult;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.domain.ExperienceLog;
import vn.ptit.snapvocab.xp.domain.XpSourceType;
import vn.ptit.snapvocab.xp.service.XpService;

/** Cung cấp bài luyện phát âm, gợi ý theo điểm yếu và ghi kết quả chấm audio qua Azure Speech. */
@Service
@RequiredArgsConstructor
public class PronunciationService {

	private static final double PASS_THRESHOLD = 75.0;
	private static final int DAILY_TARGET_COUNT = 5;
	private static final int EXERCISE_SET_SIZE = 7;
	private static final int MAX_EXPANSION_SETS = 3;

	private final CacheManager cacheManager;
	private final PronunciationUnitRepository unitRepository;
	private final PronunciationLessonRepository lessonRepository;
	private final PronunciationLessonItemRepository itemRepository;
	private final UserPronunciationAttemptRepository attemptRepository;
	private final UserPronunciationPhonemeStatRepository phonemeStatRepository;
	private final UserRepository userRepository;
	private final AzureSpeechProperties azureProperties;
	private final AzureSpeechClient azureSpeechClient;
	private final XpService xpService;
	private final ProgressService progressService;
	private final MissionTracker missionTracker;
	private final ObjectMapper objectMapper;

	/** Lấy lộ trình bài phát âm kèm tổng số bài tập và tiến độ của user. */
	@Transactional(readOnly = true)
	public CurriculumResponse getCurriculum(Long userId) {
		List<PronunciationUnit> units = unitRepository.findAllByOrderBySortOrderAscIdAsc();
		List<PronunciationLesson> lessons = lessonRepository.findAllWithUnitOrdered();
		List<PronunciationLessonItem> allItems = itemRepository.findAll();

		Map<Long, Integer> bestByItemId = loadBestByItemId(userId);
		Map<Long, List<PronunciationLessonItem>> itemsByLesson = new HashMap<>();
		for (PronunciationLessonItem item : allItems) {
			itemsByLesson.computeIfAbsent(item.getLesson().getId(), k -> new ArrayList<>()).add(item);
		}

		Map<Long, List<LessonSummaryDto>> lessonsByUnit = new LinkedHashMap<>();
		int completedLessons = 0;

		for (PronunciationLesson lesson : lessons) {
			List<PronunciationLessonItem> lessonItems = itemsByLesson.getOrDefault(lesson.getId(), List.of());
			int totalItems = lessonItems.size();
			int completedItems = 0;
			int practicedCount = 0;
			int scoreSum = 0;

			for (PronunciationLessonItem item : lessonItems) {
				Integer best = bestByItemId.get(item.getId());
				if (best != null) {
					practicedCount++;
					scoreSum += best;
					if (best >= PASS_THRESHOLD) {
						completedItems++;
					}
				}
			}

			Integer lessonBestScore = practicedCount == 0 ? null : Math.round((float) scoreSum / practicedCount);
			boolean passed = totalItems > 0 && completedItems == totalItems;
			if (passed) {
				completedLessons++;
			}

			LessonSummaryDto summary = new LessonSummaryDto(
					lesson.getId(),
					lesson.getCode(),
					lesson.getTitle(),
					parsePhonemes(lesson.getTargetPhonemesJson()),
					lesson.getTipVi(),
					lesson.getSortOrder(),
					totalItems,
					completedItems,
					lessonBestScore,
					passed
			);
			lessonsByUnit.computeIfAbsent(lesson.getUnit().getId(), k -> new ArrayList<>()).add(summary);
		}

		List<UnitDto> unitDtos = new ArrayList<>();
		for (PronunciationUnit unit : units) {
			unitDtos.add(new UnitDto(
					unit.getId(),
					unit.getCode(),
					unit.getTitle(),
					unit.getDescription(),
					unit.getSortOrder(),
					lessonsByUnit.getOrDefault(unit.getId(), List.of())
			));
		}

		long totalPassedAttempts = attemptRepository.countPassedByUserId(userId);
		return new CurriculumResponse(unitDtos.size(), lessons.size(), completedLessons, totalPassedAttempts, unitDtos);
	}

	/** Lấy một trang bài tập của bài học và kết quả tương ứng của user. */
	@Transactional(readOnly = true)
	public LessonItemsPageResponse getLessonItems(Long userId, Long lessonId, int page, int size) {
		if (page < 0) {
			throw new BadRequestAlertException("page must be >= 0");
		}
		int clampedSize = Math.max(1, Math.min(30, size));

		PronunciationLesson lesson = lessonRepository.findById(lessonId)
				.orElseThrow(() -> new ResourceNotFoundException("Pronunciation lesson not found: " + lessonId));

		List<String> targetPhonemes = parsePhonemes(lesson.getTargetPhonemesJson());
		List<PronunciationLessonItem> curatedItems = itemRepository.findByLessonIdOrderBySortOrderAscIdAsc(lessonId);
		Map<Long, Integer> bestByItemId = loadBestByItemId(userId);
		Map<String, Integer> bestByText = loadBestByText(userId);

		String primaryPhoneme = targetPhonemes.isEmpty() ? "" : normalizePhonemeKey(targetPhonemes.get(0));
		List<String> excluded = buildExcludedTexts(curatedItems);

		List<LessonItemDto> items = new ArrayList<>();
		boolean hasMore = false;

		if (page == 0) {
			for (PronunciationLessonItem item : curatedItems) {
				Integer best = bestByItemId.get(item.getId());
				if (best == null) {
					best = bestByText.get(item.getText().toLowerCase(Locale.ROOT));
				}
				items.add(new LessonItemDto(
						item.getId(),
						item.getText(),
						item.getIpa(),
						item.getMeaningVi(),
						item.getItemType(),
						item.getWordId(),
						best,
						best != null && best >= PASS_THRESHOLD,
						true
				));
			}
			if (!primaryPhoneme.isEmpty()) {
				hasMore = hasCachedExpansion(primaryPhoneme, excluded);
			}
		} else if (!primaryPhoneme.isEmpty()) {
			int offset = (page - 1) * clampedSize;
			List<ExpansionWordRow> rows = getCachedExpansionWords(
					primaryPhoneme, excluded, clampedSize + 1, offset);
			hasMore = page < MAX_EXPANSION_SETS && rows.size() > clampedSize;
			int limit = Math.min(clampedSize, rows.size());
			for (int i = 0; i < limit; i++) {
				ExpansionWordRow row = rows.get(i);
				String text = row.text();
				Long wordId = row.wordId();
				String ipa = row.ipa();
				String meaningVi = row.meaningVi();
				Integer best = bestByText.get(text.toLowerCase(Locale.ROOT));
				items.add(new LessonItemDto(
						null,
						text,
						ipa,
						meaningVi,
						"WORD",
						wordId,
						best,
						best != null && best >= PASS_THRESHOLD,
						false
				));
			}
		}

		return new LessonItemsPageResponse(
				lesson.getId(),
				lesson.getCode(),
				lesson.getTitle(),
				lesson.getUnit().getTitle(),
				targetPhonemes,
				lesson.getTipVi(),
				page,
				clampedSize,
				hasMore,
				items
		);
	}

	/** Lấy danh sách nhóm bài tập có thể luyện trong bài học phát âm. */
	@Transactional(readOnly = true)
	public LessonSetsResponse getLessonSets(Long userId, Long lessonId) {
		PronunciationLesson lesson = lessonRepository.findById(lessonId)
				.orElseThrow(() -> new ResourceNotFoundException("Pronunciation lesson not found: " + lessonId));

		List<String> targetPhonemes = parsePhonemes(lesson.getTargetPhonemesJson());
		List<PronunciationLessonItem> curatedItems = itemRepository.findByLessonIdOrderBySortOrderAscIdAsc(lessonId);
		Map<Long, Integer> bestByItemId = loadBestByItemId(userId);
		Map<String, Integer> bestByText = loadBestByText(userId);

		List<LessonSetDto> sets = new ArrayList<>();
		int completedSets = 0;

		if (!curatedItems.isEmpty()) {
			int curatedDone = 0;
			List<String> preview = new ArrayList<>();
			for (PronunciationLessonItem item : curatedItems) {
				if (preview.size() < 4) {
					preview.add(item.getText());
				}
				Integer best = bestByItemId.get(item.getId());
				if (best == null) {
					best = bestByText.get(item.getText().toLowerCase(Locale.ROOT));
				}
				if (best != null && best >= PASS_THRESHOLD) {
					curatedDone++;
				}
			}
			boolean passed = curatedDone == curatedItems.size();
			if (passed) {
				completedSets++;
			}
			sets.add(new LessonSetDto(0, true, curatedItems.size(), curatedDone, passed, preview));
		}

		String primaryPhoneme = targetPhonemes.isEmpty() ? "" : normalizePhonemeKey(targetPhonemes.get(0));
		if (!primaryPhoneme.isEmpty()) {
			List<String> excluded = buildExcludedTexts(curatedItems);
			List<ExpansionWordRow> expansionRows = getCachedExpansionWords(
					primaryPhoneme, excluded, MAX_EXPANSION_SETS * EXERCISE_SET_SIZE, 0);

			int totalExtra = expansionRows.size();
			for (int start = 0, setIdx = 1; start < totalExtra && setIdx <= MAX_EXPANSION_SETS; start += EXERCISE_SET_SIZE, setIdx++) {
				int end = Math.min(start + EXERCISE_SET_SIZE, totalExtra);
				List<ExpansionWordRow> slice = expansionRows.subList(start, end);
				int done = 0;
				List<String> preview = new ArrayList<>();
				for (ExpansionWordRow row : slice) {
					if (preview.size() < 4) {
						preview.add(row.text());
					}
					Integer best = bestByText.get(row.text().toLowerCase(Locale.ROOT));
					if (best != null && best >= PASS_THRESHOLD) {
						done++;
					}
				}
				boolean passed = !slice.isEmpty() && done == slice.size();
				if (passed) {
					completedSets++;
				}
				sets.add(new LessonSetDto(setIdx, false, slice.size(), done, passed, preview));
			}
		}

		return new LessonSetsResponse(
				lesson.getId(),
				lesson.getCode(),
				lesson.getTitle(),
				lesson.getUnit().getTitle(),
				targetPhonemes,
				lesson.getTipVi(),
				completedSets,
				sets.size(),
				sets
		);
	}

	/** Chọn bài luyện hôm nay từ lỗi phát âm, từ hay quên và các nguồn bổ sung. */
	@Transactional(readOnly = true)
	public DailyFocusResponse getDailyFocus(Long userId) {
		LocalDate today = LocalDate.now(ProgressService.ZONE);
		Instant start = today.atStartOfDay(ProgressService.ZONE).toInstant();
		Instant end = today.plusDays(1).atStartOfDay(ProgressService.ZONE).toInstant();

		Set<String> practicedToday = new HashSet<>(attemptRepository.findPracticedTextsToday(userId, start, end));
		Map<String, Integer> bestByText = loadBestByText(userId);
		List<PronunciationLesson> allLessons = lessonRepository.findAllWithUnitOrdered();
		Map<String, Long> curatedLessonByText = buildCuratedLessonLookup();

		List<UserPronunciationPhonemeStat> rawWeak =
				phonemeStatRepository.findTop5ByUserIdOrderByAvgScoreAscAttemptsCountDesc(userId);
		List<WeakPhonemeDto> weakPhonemes = new ArrayList<>();
		for (UserPronunciationPhonemeStat stat : rawWeak) {
			if (stat.getAvgScore() >= 88.0 && weakPhonemes.size() >= 3) {
				continue;
			}
			PronunciationLesson matched = findLessonForPhoneme(allLessons, stat.getPhoneme());
			weakPhonemes.add(new WeakPhonemeDto(
					stat.getPhoneme(),
					(int) Math.round(stat.getAvgScore()),
					stat.getAttemptsCount(),
					matched == null ? null : matched.getId(),
					matched == null ? null : matched.getTitle()
			));
		}

		Map<String, DailyWordCandidate> picked = new LinkedHashMap<>();

		// 1. Ưu tiên từ user phát âm dưới 75%.
		List<Object[]> weakRefs = attemptRepository.findWeakReferenceTexts(userId);
		List<String> weakSingleWords = new ArrayList<>();
		for (Object[] row : weakRefs) {
			String text = asString(row[0]);
			if (!text.isBlank() && !text.contains(" ")) {
				weakSingleWords.add(text);
			}
		}
		Map<String, DictMeta> weakMeta = loadDictMeta(weakSingleWords);
		for (Object[] row : weakRefs) {
			if (picked.size() >= DAILY_TARGET_COUNT) {
				break;
			}
			String text = asString(row[0]).trim().toLowerCase(Locale.ROOT);
			if (text.isBlank()) {
				continue;
			}
			DictMeta meta = weakMeta.get(text);
			Long wordId = meta != null ? meta.wordId() : toLong(row[2]);
			String ipa = meta != null ? meta.ipa() : "";
			String meaning = meta != null ? meta.meaningVi() : "";
			picked.putIfAbsent(text, new DailyWordCandidate(
					text, ipa, meaning, wordId, curatedLessonByText.get(text),
					"Cải thiện từ phát âm dưới 75%"));
		}

		// 2. Bổ sung các từ hay quên từ dữ liệu FSRS.
		if (picked.size() < DAILY_TARGET_COUNT) {
			for (Object[] row : attemptRepository.findLeechWordsForUser(userId)) {
				if (picked.size() >= DAILY_TARGET_COUNT) {
					break;
				}
				String text = asString(row[0]).trim().toLowerCase(Locale.ROOT);
				if (text.isBlank()) {
					continue;
				}
				picked.putIfAbsent(text, new DailyWordCandidate(
						text, wrapIpa(asString(row[2])), asString(row[3]), toLong(row[1]),
						curatedLessonByText.get(text), "Từ hay quên trong ôn tập SRS"));
			}
		}

		// 3. Bổ sung từ mới lưu trong Từ của tôi.
		if (picked.size() < DAILY_TARGET_COUNT) {
			for (Object[] row : attemptRepository.findRecentMyWordsForUser(userId)) {
				if (picked.size() >= DAILY_TARGET_COUNT) {
					break;
				}
				String text = asString(row[0]).trim().toLowerCase(Locale.ROOT);
				if (text.isBlank()) {
					continue;
				}
				picked.putIfAbsent(text, new DailyWordCandidate(
						text, wrapIpa(asString(row[2])), asString(row[3]), toLong(row[1]),
						curatedLessonByText.get(text), "Từ bạn vừa lưu gần đây"));
			}
		}

		// 4. Tìm trong từ điển các từ có âm vị user đang phát âm yếu nhất.
		if (picked.size() < DAILY_TARGET_COUNT && !weakPhonemes.isEmpty()) {
			String weakest = weakPhonemes.get(0).phoneme();
			List<String> excluded = picked.isEmpty() ? List.of("") : new ArrayList<>(picked.keySet());
			for (ExpansionWordRow row : getCachedExpansionWords(weakest, excluded, DAILY_TARGET_COUNT, 0)) {
				if (picked.size() >= DAILY_TARGET_COUNT) {
					break;
				}
				String text = row.text().trim().toLowerCase(Locale.ROOT);
				if (text.isBlank()) {
					continue;
				}
				picked.putIfAbsent(text, new DailyWordCandidate(
						text, row.ipa(), row.meaningVi(), row.wordId(),
						curatedLessonByText.get(text), "Luyện âm yếu /" + weakest + "/"));
			}
		}

		// 5. Dùng nhóm từ mẫu nếu các nguồn trên chưa đủ.
		if (picked.size() < DAILY_TARGET_COUNT) {
			for (PronunciationLesson lesson : allLessons) {
				if (picked.size() >= DAILY_TARGET_COUNT) {
					break;
				}
				for (PronunciationLessonItem item : itemRepository.findByLessonIdOrderBySortOrderAscIdAsc(lesson.getId())) {
					if (picked.size() >= DAILY_TARGET_COUNT) {
						break;
					}
					if (!"WORD".equalsIgnoreCase(item.getItemType())) {
						continue;
					}
					String key = item.getText().trim().toLowerCase(Locale.ROOT);
					picked.putIfAbsent(key, new DailyWordCandidate(
							item.getText(), item.getIpa(), item.getMeaningVi(), item.getWordId(),
							lesson.getId(), "Từ nền tảng chuẩn IPA gợi ý hôm nay"));
				}
			}
		}

		List<DailyWordDto> words = new ArrayList<>();
		int doneCount = 0;
		for (Map.Entry<String, DailyWordCandidate> entry : picked.entrySet()) {
			DailyWordCandidate c = entry.getValue();
			boolean doneToday = practicedToday.contains(entry.getKey());
			if (doneToday) {
				doneCount++;
			}
			words.add(new DailyWordDto(
					c.text(),
					c.ipa(),
					c.meaningVi(),
					c.wordId(),
					c.lessonId(),
					c.reason(),
					doneToday,
					bestByText.get(entry.getKey())
			));
		}

		return new DailyFocusResponse(today.toString(), doneCount, words.size(), weakPhonemes, words);
	}

	/** Kiểm tra audio và văn bản mẫu, gọi Azure chấm điểm, lưu kết quả rồi ghi nhận tiến độ phù hợp. */
	@Transactional
	public PronunciationAssessResponse assess(
			Long userId,
			MultipartFile audioFile,
			String referenceText,
			Long wordId,
			Long lessonItemId) {
		if (referenceText == null || referenceText.isBlank()) {
			throw new BadRequestAlertException("referenceText must not be blank.");
		}
		String trimmedRef = referenceText.trim();
		if (trimmedRef.length() > 255) {
			throw new BadRequestAlertException("referenceText must not exceed 255 characters.");
		}

		if (azureProperties.getQuotaPerDay() > 0) {
			LocalDate today = LocalDate.now(ProgressService.ZONE);
			Instant start = today.atStartOfDay(ProgressService.ZONE).toInstant();
			Instant end = today.plusDays(1).atStartOfDay(ProgressService.ZONE).toInstant();
			long todayCount = attemptRepository.findPracticedTextsToday(userId, start, end).size();
			if (todayCount >= azureProperties.getQuotaPerDay()) {
				throw new BadRequestAlertException("Daily pronunciation practice quota reached.");
			}
		}

		// Azure chấm audio theo văn bản mẫu rồi trả điểm và lỗi theo âm vị.
		AzureAssessmentResult result = azureSpeechClient.assess(audioFile, trimmedRef);

		boolean isSentence = trimmedRef.contains(" ");
		int acc = clampPercent((int) Math.round(result.accuracyScore()));
		int flu = clampPercent((int) Math.round(result.fluencyScore()));
		int comp = clampPercent((int) Math.round(result.completenessScore()));
		int pron = clampPercent((int) Math.round(result.pronScore()));
		int displayScore = isSentence ? (pron > 0 ? pron : acc) : acc;

		User user = Economy.lockUser(userRepository, userId);
		Instant now = Economy.now();
		LocalDate missionDate = MissionTracker.missionDate(now);
		missionTracker.ensureAssigned(userId, missionDate, now);

		UserPronunciationAttempt attempt = UserPronunciationAttempt.builder()
				.user(user)
				.wordId(wordId)
				.lessonItemId(lessonItemId)
				.referenceText(trimmedRef)
				.accuracyScore((double) displayScore)
				.fluencyScore(result.fluencyScore())
				.completenessScore(result.completenessScore())
				.pronScore(result.pronScore())
				.errorType(result.errorType())
				.phonemesJson(serializePhonemesJson(result.phonemes()))
				.xpAwarded(0)
				.createdAt(now)
				.build();
		attempt = attemptRepository.save(attempt);

		updatePhonemeStats(user, result.phonemes(), now);

		// Luôn lưu kết quả chấm. Chỉ khi nhận diện được lời nói mới cộng XP và ghi hoạt động học.
		boolean recognized = !"NoMatch".equalsIgnoreCase(result.recognitionStatus())
				&& !"InitialSilenceTimeout".equalsIgnoreCase(result.recognitionStatus())
				&& (displayScore > 0 || !result.phonemes().isEmpty());

		int xpAwarded = 0;
		if (recognized) {
			int baseXp = displayScore >= 85 ? 15 : (displayScore >= 70 ? 10 : (displayScore >= 50 ? 5 : 2));
			String eventKey = "pron-" + attempt.getId();
			ExperienceLog xpLog = xpService.award(userId, XpSourceType.PRONUNCIATION, baseXp, eventKey);
			xpAwarded = xpLog.getAmount();
			attempt.setXpAwarded(xpAwarded);
			attemptRepository.save(attempt);

			Map<String, Object> metadata = new LinkedHashMap<>();
			metadata.put("referenceText", trimmedRef);
			metadata.put("accuracyScore", displayScore);
			if (wordId != null) {
				metadata.put("wordId", wordId);
			}
			if (lessonItemId != null) {
				metadata.put("lessonItemId", lessonItemId);
			}
			progressService.record(userId, LearningEventType.PRONUNCIATION_PRACTICED, eventKey, metadata, now);

			if (displayScore >= 50) {
				missionTracker.apply(
						userId,
						missionDate,
						MissionTriggerEvent.PRONUNCIATION_PRACTICED,
						eventKey,
						MissionFacts.quiz(100, displayScore, 0),
						now);
			}
		}

		String feedbackVi = buildFeedbackVi(result.recognitionStatus(), displayScore, result.phonemes());
		return new PronunciationAssessResponse(
				result.recognitionStatus(),
				result.displayText(),
				trimmedRef,
				isSentence,
				acc,
				flu,
				comp,
				pron,
				displayScore,
				result.errorType(),
				result.snr(),
				result.words(),
				result.phonemes(),
				xpAwarded,
				feedbackVi,
				result.prosodyScore(),
				result.durationMs()
		);
	}

	private void updatePhonemeStats(User user, List<PhonemeScoreDto> phonemes, Instant now) {
		if (phonemes == null || phonemes.isEmpty()) {
			return;
		}
		for (PhonemeScoreDto dto : phonemes) {
			String key = normalizePhonemeKey(dto.phoneme());
			if (key.isEmpty()) {
				continue;
			}
			UserPronunciationPhonemeStat stat = phonemeStatRepository
					.findByUserIdAndPhoneme(user.getId(), key)
					.orElseGet(() -> UserPronunciationPhonemeStat.builder()
							.user(user)
							.phoneme(key)
							.avgScore(0.0)
							.attemptsCount(0)
							.lastPracticedAt(now)
							.build());
			int oldCount = stat.getAttemptsCount() == null ? 0 : stat.getAttemptsCount();
			double oldAvg = stat.getAvgScore() == null ? 0.0 : stat.getAvgScore();
			int newCount = oldCount + 1;
			double newAvg = ((oldAvg * oldCount) + dto.accuracyScore()) / newCount;
			stat.setAttemptsCount(newCount);
			stat.setAvgScore(newAvg);
			stat.setLastPracticedAt(now);
			phonemeStatRepository.save(stat);
		}
	}

	private Map<Long, Integer> loadBestByItemId(Long userId) {
		Map<Long, Integer> map = new HashMap<>();
		for (Object[] row : attemptRepository.findBestScoreByLessonItem(userId)) {
			Long itemId = toLong(row[0]);
			Double best = toDouble(row[1]);
			if (itemId != null && best != null) {
				map.put(itemId, clampPercent((int) Math.round(best)));
			}
		}
		return map;
	}

	private Map<String, Integer> loadBestByText(Long userId) {
		Map<String, Integer> map = new HashMap<>();
		for (Object[] row : attemptRepository.findBestScoreByText(userId)) {
			String text = asString(row[0]).toLowerCase(Locale.ROOT);
			Double best = toDouble(row[1]);
			if (!text.isBlank() && best != null) {
				map.put(text, clampPercent((int) Math.round(best)));
			}
		}
		return map;
	}

	private Map<String, Long> buildCuratedLessonLookup() {
		Map<String, Long> map = new HashMap<>();
		for (PronunciationLessonItem item : itemRepository.findAll()) {
			map.putIfAbsent(item.getText().trim().toLowerCase(Locale.ROOT), item.getLesson().getId());
		}
		return map;
	}

	private Map<String, DictMeta> loadDictMeta(List<String> words) {
		Map<String, DictMeta> map = new HashMap<>();
		if (words == null || words.isEmpty()) {
			return map;
		}
		List<String> distinct = new ArrayList<>(new LinkedHashSet<>(words));
		for (Object[] row : attemptRepository.findDictionaryMetaByWords(distinct)) {
			String word = asString(row[1]).trim().toLowerCase(Locale.ROOT);
			if (!word.isEmpty()) {
				map.putIfAbsent(word, new DictMeta(toLong(row[0]), wrapIpa(asString(row[2])), asString(row[3])));
			}
		}
		return map;
	}

	private PronunciationLesson findLessonForPhoneme(List<PronunciationLesson> lessons, String phoneme) {
		String key = normalizePhonemeKey(phoneme);
		if (key.isEmpty()) {
			return null;
		}
		for (PronunciationLesson lesson : lessons) {
			for (String tp : parsePhonemes(lesson.getTargetPhonemesJson())) {
				if (key.equals(normalizePhonemeKey(tp))) {
					return lesson;
				}
			}
		}
		return null;
	}

	private List<String> parsePhonemes(String json) {
		if (json == null || json.isBlank()) {
			return List.of();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<>() {});
		} catch (IOException ex) {
			return List.of();
		}
	}

	private String serializePhonemesJson(List<PhonemeScoreDto> phonemes) {
		try {
			return objectMapper.writeValueAsString(phonemes == null ? List.of() : phonemes);
		} catch (IOException ex) {
			return "[]";
		}
	}

	private static List<String> buildExcludedTexts(List<PronunciationLessonItem> items) {
		if (items == null || items.isEmpty()) {
			return List.of("");
		}
		List<String> list = new ArrayList<>(items.size());
		for (PronunciationLessonItem item : items) {
			list.add(item.getText().trim().toLowerCase(Locale.ROOT));
		}
		return list;
	}

	private static String buildFeedbackVi(String status, int score, List<PhonemeScoreDto> phonemes) {
		if ("NoMatch".equalsIgnoreCase(status) || "InitialSilenceTimeout".equalsIgnoreCase(status)) {
			return "Chưa nghe rõ giọng đọc của bạn. Hãy thử giữ mic gần hơn và đọc to, rõ ràng.";
		}
		List<String> weakList = new ArrayList<>();
		if (phonemes != null) {
			for (PhonemeScoreDto p : phonemes) {
				if (p.accuracyScore() < 70) {
					String sym = "/" + normalizePhonemeKey(p.phoneme()) + "/";
					if (!weakList.contains(sym)) {
						weakList.add(sym);
					}
				}
				if (weakList.size() >= 3) {
					break;
				}
			}
		}
		if (score >= 90) {
			return "Phát âm xuất sắc! Rất chuẩn xác và tự nhiên.";
		}
		if (score >= 75) {
			return weakList.isEmpty()
					? "Phát âm tốt! Bạn đã đạt ngưỡng chuẩn."
					: "Khá tốt! Chú ý làm rõ thêm âm " + String.join(", ", weakList) + ".";
		}
		return weakList.isEmpty()
				? "Cần luyện thêm nhịp độ và độ rõ của từng âm tiết."
				: "Hãy chú ý phát âm rõ hơn ở " + String.join(", ", weakList) + ".";
	}

	private static String normalizePhonemeKey(String phoneme) {
		if (phoneme == null) {
			return "";
		}
		return phoneme.replace("/", "").trim();
	}

	private static String wrapIpa(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String trimmed = raw.trim();
		if (trimmed.startsWith("/") && trimmed.endsWith("/")) {
			return trimmed;
		}
		return "/" + trimmed.replaceAll("^/|/$", "") + "/";
	}

	private static String asString(Object o) {
		return o == null ? "" : String.valueOf(o);
	}

	private static Long toLong(Object o) {
		if (o == null) {
			return null;
		}
		if (o instanceof Number n) {
			return n.longValue();
		}
		try {
			return Long.parseLong(String.valueOf(o));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static Double toDouble(Object o) {
		if (o == null) {
			return null;
		}
		if (o instanceof Number n) {
			return n.doubleValue();
		}
		try {
			return Double.parseDouble(String.valueOf(o));
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private boolean hasCachedExpansion(String phoneme, List<String> excluded) {
		String key = phoneme + "|" + String.join(",", excluded);
		try {
			Cache cache = cacheManager.getCache(CacheConstants.PRONUNCIATION_HAS_MORE);
			Boolean cached = cache == null ? null : cache.get(key, Boolean.class);
			if (cached != null) {
				return cached;
			}
			boolean exists = !itemRepository.existsDictionaryExpansionWord(phoneme, excluded).isEmpty();
			if (cache != null) {
				cache.put(key, exists);
			}
			return exists;
		} catch (RuntimeException ex) {
			return !itemRepository.existsDictionaryExpansionWord(phoneme, excluded).isEmpty();
		}
	}

	private List<ExpansionWordRow> getCachedExpansionWords(
			String phoneme,
			List<String> excluded,
			int limit,
			int offset
	) {
		String key = phoneme + "|" + offset + "|" + limit + "|" + String.join(",", excluded);
		try {
			Cache cache = cacheManager.getCache(CacheConstants.PRONUNCIATION_EXPANSION);
			ExpansionWordRow[] cached = cache == null ? null : cache.get(key, ExpansionWordRow[].class);
			if (cached != null) {
				return List.of(cached);
			}
			ExpansionWordRow[] fresh = toExpansionRows(
					itemRepository.findDictionaryExpansionWords(phoneme, excluded, limit, offset));
			if (cache != null) {
				cache.put(key, fresh);
			}
			return List.of(fresh);
		} catch (RuntimeException ex) {
			return List.of(toExpansionRows(
					itemRepository.findDictionaryExpansionWords(phoneme, excluded, limit, offset)));
		}
	}

	private ExpansionWordRow[] toExpansionRows(List<Object[]> rawRows) {
		ExpansionWordRow[] rows = new ExpansionWordRow[rawRows.size()];
		for (int i = 0; i < rawRows.size(); i++) {
			Object[] row = rawRows.get(i);
			rows[i] = new ExpansionWordRow(
					asString(row[0]),
					toLong(row[1]),
					wrapIpa(asString(row[2])),
					asString(row[3])
			);
		}
		return rows;
	}

	public record ExpansionWordRow(
			String text,
			Long wordId,
			String ipa,
			String meaningVi
	) implements Serializable {}

	private static int clampPercent(int value) {
		return Math.max(0, Math.min(100, value));
	}

	private record DictMeta(Long wordId, String ipa, String meaningVi) {}

	private record DailyWordCandidate(
			String text,
			String ipa,
			String meaningVi,
			Long wordId,
			Long lessonId,
			String reason
	) {}
}

