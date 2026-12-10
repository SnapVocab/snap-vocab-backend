package vn.ptit.snapvocab.vocab.domain.dto.template;

import java.time.Instant;
import java.util.List;

/**
 * Một mẫu cá nhân trong trình chọn mẫu. Topic mới dùng schemaId của mẫu vì topic chỉ hiện template thuộc schema của nó.
 */
public record MyTemplateDTO(
		Long id,
		Long schemaId,
		String name,
		long usageCount,
		List<String> frontFields,
		List<String> backFields,
		Instant updatedAt
) {
}
