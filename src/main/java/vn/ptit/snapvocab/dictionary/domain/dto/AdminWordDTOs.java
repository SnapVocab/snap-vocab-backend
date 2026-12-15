package vn.ptit.snapvocab.dictionary.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** Dữ liệu yêu cầu và phản hồi của trang quản trị từ điển. */
public final class AdminWordDTOs {

	private AdminWordDTOs() {
	}

	public record CreateWordRequest(
			@NotBlank @Size(max = 191) String word,
			@NotNull @Size(max = 20) List<@Valid @NotNull PronunciationInput> pronunciations,
			@NotNull @Size(max = 50) List<@NotBlank @Size(max = 1024) String> translations,
			@NotNull @Size(max = 100) List<@Valid @NotNull MeaningInput> meanings) {
	}

	/**
	 * Nội dung được phép sửa gồm IPA, bản dịch tiếng Việt và các nghĩa. Bản dịch ngôn ngữ khác được giữ.
	 * Nghĩa có ID được cập nhật, thiếu ID thì tạo mới, nghĩa bị bỏ khỏi body sẽ gỡ khỏi mục từ.
	 */
	public record UpdateWordRequest(
			@NotNull Long version,
			@NotNull @Size(max = 20) List<@Valid @NotNull PronunciationInput> pronunciations,
			@NotNull @Size(max = 50) List<@NotBlank @Size(max = 1024) String> translations,
			@NotNull @Size(max = 100) List<@Valid @NotNull MeaningInput> meanings) {
	}

	public record PronunciationInput(@NotBlank @Size(max = 512) String ipa, @Size(max = 100) String region) {
	}

	/** pos là mã từ loại lưu trong DB như N, V, A, dùng để đối chiếu enum. */
	public record MeaningInput(
			Long id,
			@Size(max = 50) String pos,
			@NotNull @Pattern(regexp = "vi|en") String definitionLang,
			@NotBlank @Size(max = 4000) String definition,
			@Size(max = 4000) String example) {
	}

	public record DeletedWordDTO(Long id, String word, Instant deletedAt) {
	}
}
