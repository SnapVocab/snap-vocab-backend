package vn.ptit.snapvocab.study.domain.dto;

import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;

/**
 * Một dòng thiết lập học theo bộ. customized bằng false nghĩa là đang dùng mặc định 20 thẻ mới và 200 lượt ôn.
 */
public record LibraryStudySettingsDTO(
		Long collectionId,
		String name,
		String translation,
		CollectionType type,
		int newCardsPerDay,
		int reviewCardsPerDay,
		boolean customized
) {
}
