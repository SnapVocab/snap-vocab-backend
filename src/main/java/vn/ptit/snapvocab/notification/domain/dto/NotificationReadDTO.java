package vn.ptit.snapvocab.notification.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/** Kết quả đánh dấu một thông báo đã đọc. */
public record NotificationReadDTO(Long id, @JsonProperty("isRead") Boolean isRead, Instant readAt) {
}
