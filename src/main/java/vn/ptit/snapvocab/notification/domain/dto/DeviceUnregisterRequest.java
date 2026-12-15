package vn.ptit.snapvocab.notification.domain.dto;

/** Hủy đăng ký token của người gọi. Token không thuộc người gọi hoặc đã mất trả removed bằng false. */
public record DeviceUnregisterRequest(String token) {
}
