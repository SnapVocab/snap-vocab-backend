package vn.ptit.snapvocab.badge.controller;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.badge.domain.dto.AdminBadgeDTO;
import vn.ptit.snapvocab.badge.domain.dto.RefillEstimateDTO;
import vn.ptit.snapvocab.badge.service.AdminBadgeService;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.storage.domain.dto.UploadUrlRequest;

/** API đọc và chỉnh cấu hình huy hiệu, chỉ dành cho ROLE_ADMIN. */
@RestController
@RequestMapping("/api/admin/badges")
@RequiredArgsConstructor
@Tag(name = "Admin Badges")
public class AdminBadgeController {

	private final AdminBadgeService service;

	@GetMapping
	@Operation(summary = "Danh mục huy hiệu gồm cả huy hiệu đã tắt, kèm số người đã đạt")
	public ResponseEntity<List<AdminBadgeDTO>> list() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
	}

	@GetMapping("/{id}")
	@Operation(summary = "Xem chi tiết cấu hình của huy hiệu")
	public ResponseEntity<AdminBadgeDTO> get(@PathVariable Long id) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(id));
	}

	/** Form gửi version đã đọc. Nếu admin khác vừa lưu cùng huy hiệu, service có thể trả xung đột thay vì ghi đè. */
	@PatchMapping("/{id}")
	@Operation(summary = "Sửa tên, mô tả, ảnh, thứ tự, phần thưởng hoặc trạng thái bật. Cần version")
	public ResponseEntity<AdminBadgeDTO> patch(@PathVariable Long id, @RequestBody JsonNode body) {
		return ResponseEntity.ok(service.patch(id, body));
	}

	@PostMapping("/assets/upload-url")
	@Operation(summary = "Ký URL PUT cho ảnh PNG hoặc WebP. Dùng objectName trả về làm imageKey")
	public ResponseEntity<PresignedUploadResponse> imageUploadUrl(@RequestBody UploadUrlRequest request) {
		return ResponseEntity.ok(service.imageUploadUrl(request.fileName()));
	}

	@GetMapping("/{id}/refill-estimate")
	@Operation(summary = "Đếm tài khoản đã kích hoạt, đạt ngưỡng nhưng chưa có huy hiệu")
	public ResponseEntity<RefillEstimateDTO> refillEstimate(@PathVariable Long id) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.refillEstimate(id));
	}
}
