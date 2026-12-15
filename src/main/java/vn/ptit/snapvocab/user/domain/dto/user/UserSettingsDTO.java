package vn.ptit.snapvocab.user.domain.dto.user;

import java.time.LocalTime;

/**
 * Thiết lập cá nhân hiện có.
 * @param srsReminderAt giờ nhắc ôn theo định dạng HH:mm, rỗng khi đã tắt.
 */
public record UserSettingsDTO(
		LocalTime srsReminderAt,
		boolean pushEnabled) {
}
