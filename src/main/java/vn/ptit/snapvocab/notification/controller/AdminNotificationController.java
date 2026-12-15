package vn.ptit.snapvocab.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.notification.domain.dto.AdminNotificationItemDTO;
import vn.ptit.snapvocab.notification.domain.dto.AdminNotificationPageDTO;
import vn.ptit.snapvocab.notification.domain.dto.AudienceCountDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRouteDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRevokeRequest;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRevokeResultDTO;
import vn.ptit.snapvocab.notification.domain.dto.SystemNotificationRequest;
import vn.ptit.snapvocab.notification.domain.dto.SystemNotificationResultDTO;
import vn.ptit.snapvocab.notification.service.NotificationService;
import vn.ptit.snapvocab.security.SecurityUtils;

/**
 * API quản trị thông báo. Các route này yêu cầu ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/admin/notifications")
@RequiredArgsConstructor
@Tag(name = "Admin Notifications")
public class AdminNotificationController {

	private final NotificationService notificationService;

	@GetMapping
	@Operation(summary = "Danh sách thông báo có phân trang, bộ lọc và số liệu tổng hợp")
	public ResponseEntity<AdminNotificationPageDTO> list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String type,
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String q) {
		return ResponseEntity.ok(notificationService.listAdmin(page, size, type, status, q));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Chi tiết thông báo và số liệu người dùng tương tác")
	public ResponseEntity<AdminNotificationItemDTO> get(@PathVariable Long id) {
		return ResponseEntity.ok(notificationService.getAdminNotification(id));
	}

	@GetMapping("/audience-count")
	@Operation(summary = "Đếm người học đã kích hoạt sẽ nhận thông báo hệ thống")
	public ResponseEntity<AudienceCountDTO> audienceCount() {
		return ResponseEntity.ok(notificationService.getAudienceCount());
	}

	@GetMapping("/routes")
	@Operation(summary = "Lấy danh sách đích điều hướng được phép dùng trong thông báo")
	public ResponseEntity<List<NotificationRouteDTO>> routes() {
		return ResponseEntity.ok(notificationService.getRoutes());
	}

	/** Tạo nội dung một lần theo dedupeKey rồi thêm một dòng hộp thư cho mỗi tài khoản đủ điều kiện. */
	@PostMapping
	@Operation(summary = "Gửi thông báo SYSTEM vào hộp thư của mọi tài khoản đã kích hoạt. DedupeKey giúp tránh gửi trùng")
	public ResponseEntity<SystemNotificationResultDTO> create(@Valid @RequestBody SystemNotificationRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(notificationService.createSystem(request));
	}

	/** Gỡ nội dung khỏi hộp thư người nhận. Lịch sử thao tác quản trị được ghi riêng. */
	@PostMapping("/{id}/revoke")
	@Operation(summary = "Thu hồi thông báo SYSTEM và gỡ khỏi hộp thư người học")
	public ResponseEntity<NotificationRevokeResultDTO> revoke(
			@PathVariable Long id,
			@Valid @RequestBody NotificationRevokeRequest request) {
		String adminEmail = SecurityUtils.getCurrentUserLogin().orElse("admin@snapvocab.com");
		return ResponseEntity.ok(notificationService.revokeNotification(id, request, adminEmail));
	}
}
