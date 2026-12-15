package vn.ptit.snapvocab.share.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.share.dto.ShareImportRequest;
import vn.ptit.snapvocab.share.dto.ShareImportResultDTO;
import vn.ptit.snapvocab.share.dto.SharePreviewDTO;
import vn.ptit.snapvocab.share.dto.ShareSettingsRequest;
import vn.ptit.snapvocab.share.dto.ShareStatusDTO;
import vn.ptit.snapvocab.share.service.CollectionShareService;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Collection sharing")
public class CollectionShareController {

	private final CollectionShareService shareService;

	@GetMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Xem trạng thái chia sẻ bộ từ của mình. Mã có dạng SV-XXXX-XXXX")
	public ResponseEntity<ShareStatusDTO> status(@PathVariable Long collectionId) {
		return ResponseEntity.ok(shareService.status(currentUserId(), collectionId));
	}

	@PostMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Bật chia sẻ. Giữ mã hiện tại nếu đang bật và cấp mã mới nếu đang tắt")
	public ResponseEntity<ShareStatusDTO> enable(@PathVariable Long collectionId,
			@RequestBody(required = false) ShareSettingsRequest request) {
		return ResponseEntity.ok(shareService.enable(currentUserId(), collectionId,
				request == null ? null : request.includeImages()));
	}

	@PatchMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Đổi tùy chọn sao chép ảnh cho những lượt nhập sau bằng mã hiện tại")
	public ResponseEntity<ShareStatusDTO> update(@PathVariable Long collectionId,
			@RequestBody ShareSettingsRequest request) {
		return ResponseEntity.ok(shareService.update(currentUserId(), collectionId, request.includeImages()));
	}

	@DeleteMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Tắt chia sẻ. Các bản sao đã nhập vẫn thuộc người nhận")
	public ResponseEntity<Void> disable(@PathVariable Long collectionId) {
		shareService.disable(currentUserId(), collectionId);
		return ResponseEntity.noContent().build();
	}

	/** Trích mã trong văn bản rồi đọc thông tin chia sẻ. Bước này chưa sao chép bộ từ. */
	@GetMapping("/shares/preview")
	@Operation(summary = "Xem trước nội dung chia sẻ. code có thể là toàn bộ tin nhắn đã sao chép")
	public ResponseEntity<SharePreviewDTO> preview(@RequestParam String code) {
		return ResponseEntity.ok(shareService.preview(currentUserId(), code));
	}

	/** Dùng mã còn hiệu lực để tạo bản sao theo cấu hình ảnh đã chọn. Lần gửi lại có thể nhận ID bản sao đang giữ. */
	@PostMapping("/shares/import")
	@Operation(summary = "Nhập bản sao của bộ từ được chia sẻ vào thư viện cá nhân")
	public ResponseEntity<ShareImportResultDTO> importShare(@RequestBody ShareImportRequest request) {
		return ResponseEntity.ok(shareService.importShare(currentUserId(), request.code()));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
