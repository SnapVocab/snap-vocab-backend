package vn.ptit.snapvocab.study.domain.dto;

import io.github.openspacedrepetition.Rating;
import java.time.Instant;

/**
 * Sự kiện của một rating đã được lưu, phát đồng bộ trong transaction chấm thẻ.
 * Khi bật review-metadata, lấy trạng thái thẻ, số ngày từ lần ôn trước và xác suất nhớ ngay trước rating.
 * Thẻ chưa có lịch được ghi trạng thái NEW. Hai giá trị số để trống ở lần ôn đầu.
 */
public record SrsReviewCompletedEvent(Long userId, Long collectionId, Long topicItemId,
		int reviewNumber, Rating rating, Instant reviewedAt, String idempotencyKey, String stateBefore,
		Integer daysSinceLastReview, Double retrievability) {

	public SrsReviewCompletedEvent(Long userId, Long collectionId, Long topicItemId, int reviewNumber, Rating rating,
			Instant reviewedAt, String idempotencyKey) {
		this(userId, collectionId, topicItemId, reviewNumber, rating, reviewedAt, idempotencyKey, null, null, null);
	}

	/**
	 * Nếu request có Idempotency-Key, dùng nó để nhận diện lượt gửi lại. Với app cũ thiếu key, dùng số lần ôn đã tăng dưới khóa của thẻ để nhận diện từng rating được chấp nhận.
	 */
	public String sourceKey() {
		return idempotencyKey != null ? keyedSourceKey(userId, idempotencyKey)
				: "SRS_REVIEW_COMPLETED:" + userId + ":" + topicItemId + ":" + reviewNumber;
	}

	public static String keyedSourceKey(Long userId, String idempotencyKey) {
		return "SRS_REVIEW_COMPLETED:" + userId + ":KEY:" + idempotencyKey;
	}
}
