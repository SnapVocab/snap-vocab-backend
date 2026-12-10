package vn.ptit.snapvocab.scan.domain.dto.scan;

/**
 * Body lỗi của AI, chứa code và message trong đối tượng error.
 */
public record AiErrorResponseDTO(Detail error) {

	public record Detail(String code, String message) {
	}
}

