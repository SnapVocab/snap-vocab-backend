package vn.ptit.snapvocab.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.user.domain.dto.user.UpdateProfileRequest;
import vn.ptit.snapvocab.user.domain.dto.user.UpdateUserSettingsRequest;
import vn.ptit.snapvocab.user.domain.dto.user.UserDTO;
import vn.ptit.snapvocab.user.domain.dto.user.UserSettingsDTO;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.user.service.UserService;
import vn.ptit.snapvocab.user.service.UserSettingsService;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** API hồ sơ và thiết lập cá nhân của người đang đăng nhập. */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;
	private final UserSettingsService userSettingsService;

	/** Đọc hồ sơ của người lấy từ thông tin xác thực, kèm ảnh đại diện và vật phẩm đang dùng. */
	@GetMapping("/me")
	public ResponseEntity<UserDTO> getProfile() {
		return ResponseEntity.ok(userService.getProfile(currentEmail()));
	}

	/** Nhận các trường hồ sơ mới và trả thông tin đã cập nhật. */
	@PutMapping("/me")
	public ResponseEntity<UserDTO> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
		return ResponseEntity.ok(userService.updateProfile(currentEmail(), request));
	}

	/** Đọc tùy chọn của người đang đăng nhập hoặc thiết lập mặc định. */
	@GetMapping("/me/settings")
	public ResponseEntity<UserSettingsDTO> getSettings() {
		return ResponseEntity.ok(userSettingsService.get(currentUserId()));
	}

	/** Cập nhật tùy chọn được gửi. Các trường rỗng giữ giá trị trước đó, trừ cờ xóa giờ nhắc riêng. */
	@PutMapping("/me/settings")
	public ResponseEntity<UserSettingsDTO> updateSettings(
			@Valid @RequestBody UpdateUserSettingsRequest request) {
		return ResponseEntity.ok(userSettingsService.update(currentUserId(), request));
	}

	private String currentEmail() {
		return SecurityUtils.getCurrentUserLogin()
				.orElseThrow(() -> new ResourceNotFoundException("Not authenticated"));
	}

	private Long currentUserId() {
		return userService.getCurrentUserId()
				.orElseThrow(() -> new ResourceNotFoundException("Not authenticated"));
	}
}

