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
 * SnapAdmin notification management controller.
 * ROLE_ADMIN is enforced for all /api/admin/** endpoints by SecurityConfiguration.
 */
@RestController
@RequestMapping("/api/admin/notifications")
@RequiredArgsConstructor
@Tag(name = "Admin Notifications")
public class AdminNotificationController {

	private final NotificationService notificationService;

	@GetMapping
	@Operation(summary = "List notifications with pagination, filters and summary metrics")
	public ResponseEntity<AdminNotificationPageDTO> list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) String type,
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String q) {
		return ResponseEntity.ok(notificationService.listAdmin(page, size, type, status, q));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Get single notification details and engagement stats")
	public ResponseEntity<AdminNotificationItemDTO> get(@PathVariable Long id) {
		return ResponseEntity.ok(notificationService.getAdminNotification(id));
	}

	@GetMapping("/audience-count")
	@Operation(summary = "Get count of activated learners who will receive system broadcasts")
	public ResponseEntity<AudienceCountDTO> audienceCount() {
		return ResponseEntity.ok(notificationService.getAudienceCount());
	}

	@GetMapping("/routes")
	@Operation(summary = "Get whitelist of allowed deep-link navigation routes")
	public ResponseEntity<List<NotificationRouteDTO>> routes() {
		return ResponseEntity.ok(notificationService.getRoutes());
	}

	@PostMapping
	@Operation(summary = "Broadcast in-app SYSTEM message to every activated user; dedupeKey makes it one-shot")
	public ResponseEntity<SystemNotificationResultDTO> create(@Valid @RequestBody SystemNotificationRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(notificationService.createSystem(request));
	}

	@PostMapping("/{id}/revoke")
	@Operation(summary = "Revoke a SYSTEM notification and immediately purge it from learners' inboxes")
	public ResponseEntity<NotificationRevokeResultDTO> revoke(
			@PathVariable Long id,
			@Valid @RequestBody NotificationRevokeRequest request) {
		String adminEmail = SecurityUtils.getCurrentUserLogin().orElse("admin@snapvocab.com");
		return ResponseEntity.ok(notificationService.revokeNotification(id, request, adminEmail));
	}
}
