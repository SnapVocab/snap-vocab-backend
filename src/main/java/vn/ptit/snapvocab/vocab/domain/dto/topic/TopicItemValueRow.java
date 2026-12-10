package vn.ptit.snapvocab.vocab.domain.dto.topic;

/** Một giá trị của thẻ gắn theo ID attribute để phân biệt các trường trùng tên ở nhóm khác. */
public record TopicItemValueRow(Long topicItemId, Long attributeId, String value) {
}

