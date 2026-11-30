package vn.ptit.snapvocab.badge.domain.enumeration;

/** What a badge threshold is compared against (badges.md §3). */
public enum BadgeMetric {
	/** {@code users.longest_streak_days}; a study day has a completed quiz or an accepted SRS rating. */
	LONGEST_STREAK_DAYS,
	/** Quizzes with status {@code COMPLETED}. */
	QUIZ_COMPLETED,
	/** Completed quizzes with {@code correct_count = total_units}. */
	PERFECT_QUIZ,
	/** Rows in {@code user_badge_word_credits}: distinct normalized words self-added (PD-BDG-03 = C). */
	DISTINCT_WORDS_ADDED,
	/** Passed pronunciation attempts (accuracyScore >= 75.0) recorded in {@code user_pronunciation_attempts}. */
	PRONUNCIATION_PRACTICED
}
