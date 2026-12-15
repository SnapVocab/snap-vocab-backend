package vn.ptit.snapvocab.story.domain.dto;

import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.story.domain.enumeration.StoryGenre;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenerateStoryRequest {

	/** Nguồn chọn từ, ví dụ topic, kết quả scan hoặc Từ của tôi. */
	private String source;

	private Long topicId;

	/** Số từ tự chọn từ topic khi người dùng không chỉ định. Mặc định sáu, tối đa 20. */
	private Integer wordCount;

	@Size(max = 20, message = "Maximum 20 words allowed per story")
	private List<String> words;

	private StoryGenre genre;
}
