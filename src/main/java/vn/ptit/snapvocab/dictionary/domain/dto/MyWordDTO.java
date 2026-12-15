package vn.ptit.snapvocab.dictionary.domain.dto;

import java.util.List;

/**
 * Một dòng trong danh sách Từ của tôi.
 * @param meaning bản dịch tiếng Việt đầu tiên, hoặc định nghĩa tiếng Việt nếu thiếu bản dịch.
 * @param topics các topic cá nhân đã lưu từ này.
 */
public record MyWordDTO(Long id, String word, String meaning, List<Topic> topics) {

	public record Topic(Long topicId, String topicName, Long collectionId, String collectionName) {
	}
}
