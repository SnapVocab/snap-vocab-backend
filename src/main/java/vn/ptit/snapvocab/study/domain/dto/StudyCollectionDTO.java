package vn.ptit.snapvocab.study.domain.dto;

import java.time.LocalDateTime;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;

/** Một dòng trong danh sách Bộ từ của bạn. Gồm bộ riêng và bộ hệ thống mà người học đã bắt đầu. */
public record StudyCollectionDTO(
		Long id,
		String name,
		String translation,
		CollectionType type,
		long wordCount,
		long dueCount,
        long newCount,
		LocalDateTime lastStudiedAt
) {
}
