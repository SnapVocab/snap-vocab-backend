package vn.ptit.snapvocab.progress.service;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import io.github.openspacedrepetition.Rating;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vn.ptit.snapvocab.progress.domain.enumeration.LearningEventType;
import vn.ptit.snapvocab.study.domain.dto.SrsReviewCompletedEvent;

class ProgressEventListenerTest {
	@Test
	void acceptedSrsRatingUsesTheReviewTimestampAndStableActionKey() {
		ProgressService progress = mock(ProgressService.class);
		SrsReviewCompletedEvent event = new SrsReviewCompletedEvent(7L, 3L, 21L, 4, Rating.AGAIN,
				Instant.parse("2026-10-31T17:30:00Z"), null);
		new ProgressEventListener(progress).onSrsReviewCompleted(event);
		verify(progress).record(eq(7L), eq(LearningEventType.SRS_REVIEW_COMPLETED),
				eq("SRS_REVIEW_COMPLETED:7:21:4"),
				eq(Map.of("collectionId", 3L, "topicItemId", 21L, "reviewNumber", 4, "rating", "AGAIN")),
				eq(event.reviewedAt()));
	}

	@Test
	void theCardBeforeTheRatingIsAddedOnlyWhenKnown() { // PD-ANL-07
		ProgressService progress = mock(ProgressService.class);
		new ProgressEventListener(progress).onSrsReviewCompleted(new SrsReviewCompletedEvent(7L, 3L, 21L, 1, Rating.GOOD,
				Instant.EPOCH, null, "NEW", null, null));
		new ProgressEventListener(progress).onSrsReviewCompleted(new SrsReviewCompletedEvent(7L, 3L, 22L, 5, Rating.HARD,
				Instant.EPOCH, null, "REVIEW", 12, 0.8123));
		verify(progress).record(eq(7L), eq(LearningEventType.SRS_REVIEW_COMPLETED), eq("SRS_REVIEW_COMPLETED:7:21:1"),
				eq(Map.of("collectionId", 3L, "topicItemId", 21L, "reviewNumber", 1, "rating", "GOOD", "stateBefore", "NEW")),
				eq(Instant.EPOCH));
		verify(progress).record(eq(7L), eq(LearningEventType.SRS_REVIEW_COMPLETED), eq("SRS_REVIEW_COMPLETED:7:22:5"),
				eq(Map.of("collectionId", 3L, "topicItemId", 22L, "reviewNumber", 5, "rating", "HARD", "stateBefore", "REVIEW",
						"daysSinceLastReview", 12, "retrievability", 0.8123)),
				eq(Instant.EPOCH));
	}

	@Test
	void withAnIdempotencyKeyTheClientKeyIdentifiesTheRating() {
		SrsReviewCompletedEvent event = new SrsReviewCompletedEvent(7L, 3L, 21L, 4, Rating.GOOD, Instant.EPOCH, "k1");
		org.assertj.core.api.Assertions.assertThat(event.sourceKey()).isEqualTo("SRS_REVIEW_COMPLETED:7:KEY:k1")
				.isEqualTo(SrsReviewCompletedEvent.keyedSourceKey(7L, "k1"));
	}
}
