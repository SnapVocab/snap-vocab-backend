package vn.ptit.snapvocab.adminstats.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.CoinDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ErrorCount;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ScanConfig;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ScanDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.Thresholds;

/**
 * GET /api/admin/analytics; must match snapAdmin/src/domains/admin-analytics/types.ts field for field.
 * internalExcluded: non-admin accounts left out for users.is_internal (PD-ANL-02).
 */
public record AdminAnalyticsDTO(Instant generatedAt, int days, Learning learning, Retention retention, Economy economy,
		Scan scan, Previous previous, long internalExcluded, Thresholds thresholds) {

	/** The KPI totals over the previous window of the same length, for ▲/▼ (B4). */
	public record Previous(long learners, long reviews, long newWords, long quizAnswers, long coinIn, long coinOut,
			long scans) {}

	/**
	 * learners = learners with ≥ 1 learning event in the window (the Dashboard's active learner, Q-ACT7).
	 * quizLearners = learners with ≥ 1 answer in a completed quiz of the window (A-QUIZLEARNERS).
	 */
	public record Learning(Cards cards, List<LearningDay> daily, long learners, Ratings ratings,
			RecallByLearner recallByLearner, QuizSessions quizSessions, long quizLearners, List<TopicStat> topics,
			List<HardWord> hardWords) {}

	/**
	 * PD-ANL-03: recall per learner, then averaged, so one learner with many reviews weighs as one. learners = learners
	 * with ≥ 1 rated later review (the contributors to Ratings' four counts). mean, low, high: mean of each learner's
	 * recalled / rated and its 95% percentile-bootstrap interval resampling learners; null with no such learner.
	 */
	public record RecallByLearner(long learners, Double mean, Double low, Double high) {}

	/**
	 * SRS ratings in the window, read from learning_events.metadata (written since 2026-10-31). The four ratings count a
	 * card's second and later reviews; its first rating is learning, not recall, so it is counted apart (firstReviews).
	 * unrated = reviews whose event carries no rating (older events).
	 */
	public record Ratings(long again, long hard, long good, long easy, long firstReviews, long unrated) {}

	/** Quizzes started in the window, by outcome; expired includes IN_PROGRESS past the session TTL. */
	public record QuizSessions(long completed, long cancelled, long expired, long inProgress) {}

	/** "new" is a Java keyword: the component is renamed, the JSON key is not. */
	public record Cards(@JsonProperty("new") long newCount, long learning, long relearning, long review, long mastered,
			long suspended, long dueToday) {}

	/** rated / recalled: later reviews with a rating / not AGAIN (Ratings); learners: active learners that day (Q-DAILY). */
	public record LearningDay(String date, long reviews, long newWords, long quizAnswers, long quizCorrect, long learners,
			long rated, long recalled) {}

	public record TopicStat(long collectionId, long rootId, String rootName, long topicId, String name, long answers,
			long correct, long learners) {}

	public record HardWord(String word, long collectionId, long rootId, long topicId, String topicName, long answers,
			long wrong, long lapses, long learners) {}

	/**
	 * currentReached: as longestReached, over the chains alive today (pending Streak Freeze included). freeze30d: Streak
	 * Freeze days of the last 30 days; fixed like the rest of retention.
	 */
	public record Retention(long activated, List<Cohort> cohorts, List<Long> longestReached, List<Long> currentReached,
			Freeze freeze30d, List<Segment> segments) {}

	public record Freeze(long days, long learners) {}

	public record Cohort(String weekStart, long size, List<Long> active) {}

	public record Segment(SegmentId id, long count) {}

	public enum SegmentId { STREAK_AT_RISK, IDLE_8_30, NEVER_STUDIED, PENDING_EMAIL }

	/** daily coinIn = inByMission + inBadges (BADGE_REWARD). */
	public record Economy(List<CoinDay> daily, List<MissionCoin> inByMission, long inBadges, long adjustments,
			List<ItemSales> sales, long circulation) {}

	public record MissionCoin(String code, long coin) {}

	public record ItemSales(String code, long purchases, long coin, long prevPurchases) {}

	public record Scan(ScanConfig config, String modelVersion, List<ScanDay> daily, Funnel funnel,
			Reliability reliability, Latency latency, List<ErrorCount> errors, long quotaHitLearners,
			List<UnmappedLabel> unmappedLabels) {}

	/** saved is null until a saved word carries its source scan (KT-A7). */
	public record Funnel(long submitted, long done, long withLabels, long withWord, Long saved) {}

	public record Reliability(@JsonProperty("HIGH") long high, @JsonProperty("MEDIUM") long medium,
			@JsonProperty("LOW") long low) {}

	public record Latency(Long p50Ms, Long p95Ms, Long p99Ms) {}

	public record UnmappedLabel(String label, long scans, long learners, String lastSeen) {}
}
