package vn.ptit.snapvocab.progress.domain.dto;

/** savedWords chỉ đếm từ trong bộ cá nhân của người học. */
public record HomeWidgetDTO(long totalWords, long learnedCount, long masteredCount, long dueCount, int currentStreak,
		long savedWords) {
}
