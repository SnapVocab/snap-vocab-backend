package vn.ptit.snapvocab.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.notification.domain.dto.NotificationPageDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationReadDTO;
import vn.ptit.snapvocab.notification.domain.dto.ReadAllResultDTO;
import vn.ptit.snapvocab.notification.domain.dto.UnreadCountDTO;
import vn.ptit.snapvocab.notification.service.NotificationService;
import vn.ptit.snapvocab.security.SecurityUtils;

/** API hộp thư của người học. Dùng user hiện tại từ JWT để đọc và đánh dấu thông báo. */
@RestController
@RequestMapping("/api/me/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications")
public class NotificationController {

	private final NotificationService notificationService;

	@GetMapping
	@Operation(summary = "Đọc hộp thư mới nhất trước. Dùng nextCursor của trang trước để đọc tiếp")
	public ResponseEntity<NotificationPageDTO> list(@RequestParam(required = false) Long cursor,
			@RequestParam(required = false) Integer size) {
		return ResponseEntity.ok(notificationService.list(currentUserId(), cursor, size));
	}

	@GetMapping("/unread-count")
	@Operation(summary = "Đếm thông báo chưa đọc cho biểu tượng chuông trên màn hình chính")
	public ResponseEntity<UnreadCountDTO> unreadCount() {
		return ResponseEntity.ok(notificationService.unreadCount(currentUserId()));
	}

	@PutMapping("/{id}/read")
	@Operation(summary = "Đánh dấu một thông báo đã đọc. Gửi lại giữ thời điểm đọc ban đầu")
	public ResponseEntity<NotificationReadDTO> markRead(@PathVariable Long id) {
		return ResponseEntity.ok(notificationService.markRead(currentUserId(), id));
	}

	@PostMapping("/read-all")
	@Operation(summary = "Đánh dấu tất cả thông báo chưa đọc là đã đọc")
	public ResponseEntity<ReadAllResultDTO> markAllRead() {
		return ResponseEntity.ok(notificationService.markAllRead(currentUserId()));
	}

	static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
