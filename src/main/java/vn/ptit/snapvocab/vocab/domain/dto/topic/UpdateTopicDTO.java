package vn.ptit.snapvocab.vocab.domain.dto.topic;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Trường tên và mô tả admin có thể sửa trên topic hệ thống, dùng cùng giới hạn như lúc tạo. */
public record UpdateTopicDTO(
		@NotBlank @Size(min = 2, max = 100) String name,
		@Size(max = 255) String translation,
		@Size(max = 5000) String description,
		@Size(max = 5000) String descriptionTranslation) {
}
