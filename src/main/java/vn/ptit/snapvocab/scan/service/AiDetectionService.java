package vn.ptit.snapvocab.scan.service;

import vn.ptit.snapvocab.scan.exception.ScanException;

import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectResponseDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanImage;

/** Hợp đồng giữa worker backend và dịch vụ AI nhận diện vật thể. */
public interface AiDetectionService {

	/**
	 * Gửi bytes ảnh cho AI và chờ kết quả nhận diện.
	 * @param requestId ID gửi trong X-Request-Id để đối chiếu log của hai dịch vụ.
	 * @throws ScanException nếu gọi AI thất bại.
	 */
	AiDetectResponseDTO detect(ScanImage image, String requestId);

	/**
	 * Gửi URL đọc ảnh đã ký để AI tự tải và trả kết quả.
	 * @param requestId ID gửi trong X-Request-Id để đối chiếu log của hai dịch vụ.
	 * @throws ScanException nếu gọi AI thất bại.
	 */
	AiDetectResponseDTO detectByUrl(String imageUrl, String requestId);

	/** Cho biết triển khai đang dùng callback cho kết quả AI hay không. */
	default boolean isAsyncEnabled() {
		return false;
	}

	/**
	 * Gửi job để AI xử lý nền và trả kết quả về URL callback.
	 * @param requestId ID gửi cả trong request_id và X-Request-Id.
	 * @throws ScanException nếu AI không nhận job.
	 */
	void submitByUrl(String imageUrl, String requestId);
}

