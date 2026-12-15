package vn.ptit.snapvocab.story.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.story.domain.enumeration.AiProviderType;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FetchModelsRequest {

	/** Có thể gửi ID provider đã lưu để tái sử dụng khóa đã mã hóa khi apiKey bỏ trống. */
	private Long providerId;
	private AiProviderType providerType;
	private String baseUrl;
	private String apiKey;
}

