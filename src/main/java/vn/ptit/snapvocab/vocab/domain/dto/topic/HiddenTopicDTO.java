package vn.ptit.snapvocab.vocab.domain.dto.topic;

import java.time.Instant;

/** Một topic hệ thống đã ẩn. learners đếm người có dữ liệu học ở topic và các topic con. */
public record HiddenTopicDTO(Long id, String name, String translation, Long parentId, String parentName, Instant hiddenAt,
		String hiddenBy, String reason, int subtopics, int learners) {
}
