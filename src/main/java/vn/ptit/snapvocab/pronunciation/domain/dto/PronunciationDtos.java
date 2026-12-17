package vn.ptit.snapvocab.pronunciation.domain.dto;

import java.util.List;

public final class PronunciationDtos {

	private PronunciationDtos() {}

	public record CurriculumResponse(
			int totalUnits,
			int totalLessons,
			int completedLessons,
			long totalPassedAttempts,
			List<UnitDto> units
	) {}

	public record UnitDto(
			Long id,
			String code,
			String title,
			String description,
			int sortOrder,
			List<LessonSummaryDto> lessons
	) {}

	public record LessonSummaryDto(
			Long id,
			String code,
			String title,
			List<String> targetPhonemes,
			String tipVi,
			int sortOrder,
			int totalItems,
			int completedItems,
			Integer bestScore,
			boolean passed
	) {}

	public record LessonItemsPageResponse(
			Long lessonId,
			String lessonCode,
			String lessonTitle,
			String unitTitle,
			List<String> targetPhonemes,
			String tipVi,
			int page,
			int size,
			boolean hasMore,
			List<LessonItemDto> items
	) {}

	public record LessonSetsResponse(
			Long lessonId,
			String lessonCode,
			String lessonTitle,
			String unitTitle,
			List<String> targetPhonemes,
			String tipVi,
			int completedSets,
			int totalSets,
			List<LessonSetDto> sets
	) {}

	public record LessonSetDto(
			int setIndex,
			boolean curated,
			int totalItems,
			int completedItems,
			boolean passed,
			List<String> previewWords
	) {}

	public record LessonItemDto(
			Long itemId,
			String text,
			String ipa,
			String meaningVi,
			String itemType,
			Long wordId,
			Integer bestScore,
			boolean passed,
			boolean curated
	) {}

	public record DailyFocusResponse(
			String date,
			int doneCount,
			int totalCount,
			List<WeakPhonemeDto> weakPhonemes,
			List<DailyWordDto> words
	) {}

	public record WeakPhonemeDto(
			String phoneme,
			int avgScore,
			int attemptsCount,
			Long suggestedLessonId,
			String suggestedLessonTitle
	) {}

	public record DailyWordDto(
			String text,
			String ipa,
			String meaningVi,
			Long wordId,
			Long lessonId,
			String reason,
			boolean doneToday,
			Integer bestScore
	) {}

	public record PronunciationAssessResponse(
			String recognitionStatus,
			String displayText,
			String referenceText,
			boolean isSentence,
			int accuracyScore,
			int fluencyScore,
			int completenessScore,
			int pronScore,
			int displayScore,
			String errorType,
			Double snr,
			List<WordResultDto> words,
			List<PhonemeScoreDto> phonemes,
			int xpAwarded,
			String feedbackVi,
			Integer prosodyScore,
			Long durationMs
	) {}

	public record WordResultDto(
			String word,
			int accuracyScore,
			String errorType,
			List<PhonemeScoreDto> phonemes,
			List<SyllableDto> syllables
	) {}

	public record PhonemeScoreDto(
			String phoneme,
			int accuracyScore,
			Long offsetMs,
			Long durationMs,
			List<SoundCandidateDto> candidates
	) {}

	public record SoundCandidateDto(String phoneme, int score) {}

	public record SyllableDto(
			String syllable,
			int accuracyScore
	) {}
}

