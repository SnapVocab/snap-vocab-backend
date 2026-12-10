package vn.ptit.snapvocab.notification.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Service kiểm tra route theo danh sách được phép. Route lạ trả ROUTE_NOT_ALLOWED. */
public record SystemNotificationRequest(
		@NotBlank @Size(max = 100) String title,
		@NotBlank @Size(max = 1000) String content,
		String route,
		@NotNull @Pattern(regexp = "[a-z0-9-]{3,100}") String dedupeKey) {

	/** Bỏ khoảng trắng ở hai đầu trước khi kiểm tra độ dài để kiểm tra đúng chuỗi sẽ lưu. */
	public SystemNotificationRequest {
		title = title == null ? null : title.strip();
		content = content == null ? null : content.strip();
	}
}
