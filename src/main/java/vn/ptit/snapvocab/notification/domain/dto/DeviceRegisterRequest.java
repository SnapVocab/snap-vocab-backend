package vn.ptit.snapvocab.notification.domain.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * platform là chuỗi để service trả lỗi validation nếu lạ. Token sai dùng mã INVALID_DEVICE_TOKEN.
 */
public record DeviceRegisterRequest(String token, @NotNull @Pattern(regexp = "IOS|ANDROID") String platform) {
}
