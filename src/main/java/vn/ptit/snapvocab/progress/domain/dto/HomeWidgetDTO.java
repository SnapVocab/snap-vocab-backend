package vn.ptit.snapvocab.progress.domain.dto;

/** {@code savedWords}: words in the learner's own collections, system collections excluded (see ProgressSummaryDTO). */
public record HomeWidgetDTO(long totalWords, long learnedCount, long masteredCount, long dueCount, int currentStreak,
		long savedWords) {
}
