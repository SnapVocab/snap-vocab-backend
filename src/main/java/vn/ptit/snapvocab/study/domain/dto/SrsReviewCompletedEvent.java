package vn.ptit.snapvocab.study.domain.dto;

import io.github.openspacedrepetition.Rating;
import java.time.Instant;

/**
 * One persisted rating, published synchronously in the review transaction.
 *
 * <p>PD-ANL-07, the card as it was just before this rating (admin_analytics_backend.md §5.4), all null when
 * {@code snapvocab.study.review-metadata} is off: stateBefore = fsrs_records.state, NEW when the card had no record;
 * daysSinceLastReview = whole days from its previous rating to this one, as FSRS counts them; retrievability = FSRS
 * recall probability at this rating, 0–1. The two numbers are null on a card's first rating.
 */
public record SrsReviewCompletedEvent(Long userId, Long collectionId, Long topicItemId,
		int reviewNumber, Rating rating, Instant reviewedAt, String idempotencyKey, String stateBefore,
		Integer daysSinceLastReview, Double retrievability) {

	public SrsReviewCompletedEvent(Long userId, Long collectionId, Long topicItemId, int reviewNumber, Rating rating,
			Instant reviewedAt, String idempotencyKey) {
		this(userId, collectionId, topicItemId, reviewNumber, rating, reviewedAt, idempotencyKey, null, null, null);
	}

	/**
	 * With an Idempotency-Key the client's key identifies the rating, so a retried POST finds it and replays.
	 * Without one (older apps), the card's locked, increasing reps identifies each accepted rating.
	 */
	public String sourceKey() {
		return idempotencyKey != null ? keyedSourceKey(userId, idempotencyKey)
				: "SRS_REVIEW_COMPLETED:" + userId + ":" + topicItemId + ":" + reviewNumber;
	}

	public static String keyedSourceKey(Long userId, String idempotencyKey) {
		return "SRS_REVIEW_COMPLETED:" + userId + ":KEY:" + idempotencyKey;
	}
}
