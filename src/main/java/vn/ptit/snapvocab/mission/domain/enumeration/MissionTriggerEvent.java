package vn.ptit.snapvocab.mission.domain.enumeration;

import java.util.Set;

/** Các hành động đã được backend định nghĩa. Mỗi mẫu lắng nghe một loại hành động. */
public enum MissionTriggerEvent {
	QUIZ_COMPLETED,
	LEARNING_ACTIVITY_RECORDED,
	TOPIC_ITEM_CREATED,
	SHOP_ITEM_PURCHASED,
	BOOSTER_USED,
	/** Rating đầu tiên của một thẻ trong ngày, gồm thẻ mới hoặc đến hạn. */
	SRS_REVIEW_COMPLETED,
	/** Lưu từ có thể dùng cho quiz từ một job scan đã hoàn tất của user và đã nhận diện từ đó. */
	SCAN_WORD_SAVED,
	/** Một lần luyện phát âm có điểm nhận diện hợp lệ do Azure Speech trả về. */
	PRONUNCIATION_PRACTICED;

	/**
	 * Các hành động app cũ có thể hiển thị khi không gửi X-Mission-Triggers. Danh mục phải đủ năm nhiệm vụ cho tập này.
	 */
	public static final Set<MissionTriggerEvent> LEGACY = Set.of(QUIZ_COMPLETED, LEARNING_ACTIVITY_RECORDED,
			TOPIC_ITEM_CREATED, SHOP_ITEM_PURCHASED, BOOSTER_USED);
}
