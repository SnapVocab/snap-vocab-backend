package vn.ptit.snapvocab.scan.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanHistoryItemDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanQuotaDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanResultDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanStatusDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanSubmitRequest;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanSubmitResponse;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanUploadUrlRequest;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.scan.service.ScanService;

/**
 * Điểm vào của luồng scan ảnh thành từ vựng.
 * App xin URL, PUT ảnh lên MinIO, gửi objectKey để tạo job rồi poll requestId đến khi DONE hoặc FAILED.
 * Cùng đường dẫn POST /api/scan còn có luồng multipart cũ chờ kết quả đồng bộ, phân biệt bằng Content-Type.
 */
@RestController
@RequestMapping("/api/scan")
@RequiredArgsConstructor
public class ScanController {

	private final ScanService scanService;

	/** @deprecated Dùng luồng xin URL, submit bằng JSON rồi poll requestId. */
	@Deprecated
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<ScanResultDTO> scan(@RequestParam("file") MultipartFile file) {
		return ResponseEntity.ok(scanService.scanImage(file));
	}

	/**
	 * Tạo URL để upload ảnh để thực hiện scan. (Là presigned URL, mobile upload trực tiếp lên storage server, giảm tải cho backend)
	 * @param request chứa contentType của ảnh cần upload
	 * @return PresignedUploadResponse chứa URL và các thông tin cần thiết để upload ảnh (ObjectName, ContentType, ExpiredAt)
	 */
	@PostMapping("/upload-url")
	public ResponseEntity<PresignedUploadResponse> createUploadUrl(@Valid @RequestBody ScanUploadUrlRequest request) {
		return ResponseEntity.ok(scanService.createUploadUrl(request.contentType()));
	}

	/**
	 * Sau khi upload ảnh lên MinIO, mobile gọi endpoint này để backend đưa yêu cầu scan vào hàng đợi.
	 *
	 * @param request chứa objectKey của ảnh đã upload. Worker dùng key này để tạo URL đọc ảnh cho AI service.
	 * @return HTTP 202 kèm requestId để mobile gọi GET /api/scan/{requestId} và theo dõi kết quả.
	 */
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<ScanSubmitResponse> submit(@Valid @RequestBody ScanSubmitRequest request) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(scanService.submit(request.objectKey()));
	}

	/** Trả số lượt đã dùng, lượt còn lại và thời điểm reset cho camera. */
	@GetMapping("/quota")
	public ResponseEntity<ScanQuotaDTO> quota() {
		return ResponseEntity.ok(scanService.getQuota());
	}

	/** Lịch sử scan của người gọi, mới nhất trước, để mở lại lượt đã rời màn hình chờ. */
	@GetMapping("/history")
	public ResponseEntity<PaginationObject<List<ScanHistoryItemDTO>>> history(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return ResponseEntity.ok(scanService.getHistory(page, size));
	}

	/** Poll trạng thái theo requestId. Kết quả nhận diện chỉ có khi job đã DONE. */
	@GetMapping("/{requestId}")
	public ResponseEntity<ScanStatusDTO> status(@PathVariable String requestId) {
		return ResponseEntity.ok(scanService.getStatus(requestId));
	}
}

