package vn.ptit.snapvocab.study.domain.dto;

import java.time.LocalDateTime;
import vn.ptit.snapvocab.mnemonic.dto.MnemonicDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemData;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;

/**
 * collectionName cho biết bộ từ nguồn khi phiên trộn nhiều bộ.
 * forgetCount là số lần đã quên và mnemonic là mẹo của riêng user, nếu đã tạo.
 */
public record StudyCardDTO(
		TopicItemData item,
		Long topicId,
		String collectionName,
		CardState state,
		LocalDateTime due,
		int forgetCount,
		MnemonicDTO mnemonic
) {
}
