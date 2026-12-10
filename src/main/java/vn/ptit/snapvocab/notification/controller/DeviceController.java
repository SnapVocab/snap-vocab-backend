package vn.ptit.snapvocab.notification.controller;

import static vn.ptit.snapvocab.notification.controller.NotificationController.currentUserId;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.notification.domain.dto.DeviceDTO;
import vn.ptit.snapvocab.notification.domain.dto.DeviceRegisterRequest;
import vn.ptit.snapvocab.notification.domain.dto.DeviceUnregisterRequest;
import vn.ptit.snapvocab.notification.domain.dto.DeviceUnregisterResultDTO;
import vn.ptit.snapvocab.notification.domain.enumeration.DevicePlatform;
import vn.ptit.snapvocab.notification.service.DeviceTokenService;

/** Đăng ký và hủy push token Expo của thiết bị hiện tại. */
@RestController
@RequestMapping("/api/me/devices")
@RequiredArgsConstructor
@Tag(name = "Notifications")
public class DeviceController {

	private final DeviceTokenService deviceTokenService;

	@PostMapping
	@Operation(summary = "Đăng ký hoặc làm mới push token. Chuyển token sang tài khoản hiện tại khi thiết bị đổi tài khoản")
	public ResponseEntity<DeviceDTO> register(@Valid @RequestBody DeviceRegisterRequest request) {
		return ResponseEntity.ok(deviceTokenService.register(currentUserId(), request.token(),
				DevicePlatform.valueOf(request.platform())));
	}

	@PostMapping("/unregister")
	@Operation(summary = "Gỡ push token của thiết bị trước khi đăng xuất. Trả 200 kể cả khi token đã được gỡ")
	public ResponseEntity<DeviceUnregisterResultDTO> unregister(@RequestBody DeviceUnregisterRequest request) {
		return ResponseEntity.ok(deviceTokenService.unregister(currentUserId(), request.token()));
	}
}
