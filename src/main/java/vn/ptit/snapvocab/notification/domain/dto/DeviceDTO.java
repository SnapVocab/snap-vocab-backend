package vn.ptit.snapvocab.notification.domain.dto;

import java.time.Instant;
import vn.ptit.snapvocab.notification.domain.enumeration.DevicePlatform;

/** Thiết bị đã đăng ký nhận thông báo đẩy. */
public record DeviceDTO(DevicePlatform platform, Instant lastSeenAt) {
}
