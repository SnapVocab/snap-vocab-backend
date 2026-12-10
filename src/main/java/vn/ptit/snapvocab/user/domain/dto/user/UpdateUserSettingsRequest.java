package vn.ptit.snapvocab.user.domain.dto.user;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.LocalTime;

/**
 * Chỉ sửa trường có giá trị. srsReminderCleared dùng để tắt nhắc vì thời gian null mang nghĩa giữ giá trị đã lưu.
 */
// App cũ có thể gửi tùy chọn đã bỏ. Backend bỏ qua các trường đó.
@JsonIgnoreProperties({"uiLanguage", "theme", "dailyGoal", "studySessionCardLimit"})
public record UpdateUserSettingsRequest(
		@JsonFormat(pattern = "HH:mm")
		LocalTime srsReminderAt,

		Boolean srsReminderCleared,

		Boolean pushEnabled
) {
}

