package vn.ptit.snapvocab.notification.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;

/** Trang hộp thư trả nextCursor rỗng khi không cần đọc tiếp. */
public record NotificationPageDTO(List<Item> items, Long nextCursor) {

	/** id là khóa user_notifications, dùng cho cursor và thao tác đánh dấu đã đọc. */
	public record Item(Long id, NotificationType type, String title, String content, String route,
			@JsonProperty("isRead") Boolean isRead, Instant readAt, Instant createdAt) {
	}
}
