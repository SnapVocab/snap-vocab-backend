package vn.ptit.snapvocab.user.service;

import vn.ptit.snapvocab.user.domain.User;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.user.domain.UserSettings;
import vn.ptit.snapvocab.user.domain.dto.user.UpdateUserSettingsRequest;
import vn.ptit.snapvocab.user.domain.dto.user.UserSettingsDTO;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.user.repository.UserSettingsRepository;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Đọc thiết lập và tạo giá trị mặc định ở lần đọc đầu tiên. */
@Service
@RequiredArgsConstructor
public class UserSettingsService {

	private final UserSettingsRepository userSettingsRepository;
	private final UserRepository userRepository;

	/** Đọc tùy chọn của user hoặc dựng giá trị mặc định nếu chưa có bản ghi. */
	@Transactional
	public UserSettingsDTO get(Long userId) {
		return toDto(getOrCreate(userId));
	}

	/**
	 * Chỉ cập nhật trường app gửi giá trị. Dùng {@code srsReminderCleared} để tắt nhắc ôn vì null biểu thị giữ nguyên.
	 */
	@Transactional
	public UserSettingsDTO update(Long userId, UpdateUserSettingsRequest request) {
		UserSettings settings = getOrCreate(userId);

		if (Boolean.TRUE.equals(request.srsReminderCleared())) {
			settings.setSrsReminderAt(null);
		} else if (request.srsReminderAt() != null) {
			settings.setSrsReminderAt(request.srsReminderAt());
		}
		if (request.pushEnabled() != null) {
			settings.setPushEnabled(request.pushEnabled());
		}

		return toDto(userSettingsRepository.save(settings));
	}

	private UserSettings getOrCreate(Long userId) {
		var existing = userSettingsRepository.findById(userId);
		UserSettings settings;
		if (existing.isPresent()) {
			settings = existing.get();
		} else {
			User user = userRepository.findById(userId)
					.orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));
			settings = new UserSettings();
			settings.setUser(user);
		}

		return existing.isPresent() ? settings : userSettingsRepository.save(settings);
	}

	private UserSettingsDTO toDto(UserSettings settings) {
		return new UserSettingsDTO(
				settings.getSrsReminderAt(),
				settings.isPushEnabled());
	}
}
