package vn.ptit.snapvocab.study.domain.dto;

import java.util.List;

/** Phiên học ưu tiên thẻ đến hạn, sau đó lấy từ mới trong giới hạn hôm nay. */
public record StudyQueueDTO(
		int limit,
		List<StudyCardDTO> cards
) {
}
