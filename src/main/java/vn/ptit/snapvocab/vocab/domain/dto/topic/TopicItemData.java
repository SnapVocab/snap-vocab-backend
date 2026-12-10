package vn.ptit.snapvocab.vocab.domain.dto.topic;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Dữ liệu của một thẻ theo mô hình EAV. Jackson đưa tên nhóm lên cấp gốc JSON.
 * Ví dụ main là một object, examples là mảng object nếu nhóm được phép lặp.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class TopicItemData {

	private Long topicItemId;
	private Instant createdAt;

	/**
	 * Các nhóm được tra theo tên như main hoặc examples. Jackson đọc và ghi chúng ngay ở cấp ngoài cùng của JSON.
	 */
	@JsonAnyGetter
	@JsonAnySetter
	@Builder.Default
	private Map<String, Object> groups = new LinkedHashMap<>();
}

