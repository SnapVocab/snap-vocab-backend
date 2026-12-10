package vn.ptit.snapvocab.progress.domain.dto;

/**
 * totalWords là số thẻ trong thư viện học, gồm bộ riêng và bộ hệ thống đã bắt đầu học.
 * savedWords chỉ đếm thẻ trong bộ cá nhân.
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
