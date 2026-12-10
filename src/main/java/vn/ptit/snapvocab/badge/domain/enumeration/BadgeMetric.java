package vn.ptit.snapvocab.badge.domain.enumeration;

/** Chỉ số dùng so với ngưỡng để quyết định người học đạt huy hiệu. */
public enum BadgeMetric {
	/** Streak dài nhất ghi trong users.longest_streak_days. Ngày học được ghi nhận qua quiz, ôn thẻ hoặc lưu từ scan. */
	LONGEST_STREAK_DAYS,
	/** Số quiz ở trạng thái COMPLETED. */
	QUIZ_COMPLETED,
	/** Số quiz hoàn thành có số câu đúng bằng tổng số câu. */
	PERFECT_QUIZ,
	/** Số từ tự thêm đã chuẩn hóa và phân biệt theo user trong user_badge_word_credits. */
	DISTINCT_WORDS_ADDED,
	/** Số lần chấm phát âm đạt ít nhất 75 điểm. */
	PRONUNCIATION_PRACTICED
}
