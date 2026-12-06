package vn.ptit.snapvocab.progress.domain.dto;

/**
 * {@code totalWords} is the study library (own collections plus started system ones), the base of the learned split;
 * {@code savedWords} counts only the learner's own collections, the words they actually saved.
 */
public record ProgressSummaryDTO(
		long totalWords,
		long learnedCount,
		long reviewingCount,
		long masteredCount,
		long dueCount,
		Double accuracy,
		long reviewCount,
		long completedQuizCount,
		long savedWords) {
}
