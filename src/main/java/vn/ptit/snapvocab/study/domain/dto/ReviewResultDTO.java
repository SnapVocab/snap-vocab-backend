package vn.ptit.snapvocab.study.domain.dto;

import java.time.LocalDateTime;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;

/**
 * xpAwarded gồm phần booster và bằng 0 nếu thẻ đã được ôn hôm nay.
 * becameMastered chỉ bật ở lượt vừa đạt mức thuộc. forgetCount tăng mỗi lần chọn Quên, app có thể gợi ý tạo mẹo từ lần thứ hai.
 */
public record ReviewResultDTO(
		Long topicItemId,
		CardState state,
		LocalDateTime due,
		Float stability,
		Float difficulty,
		Integer reps,
		Integer lapses,
		int xpAwarded,
		boolean becameMastered,
		int forgetCount
) {
}
