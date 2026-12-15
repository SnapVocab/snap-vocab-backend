package vn.ptit.snapvocab.vocab.domain.dto.topic;

/** Topic nhận từ mới khi người học chưa chọn nơi lưu. */
public record DefaultTopicDTO(
		Long collectionId,
		String collectionName,
		String collectionTranslation,
		Long topicId,
		String topicName,
		String topicTranslation,
		Long activeTemplateId
) {
}
