package vn.ptit.snapvocab.webauthn.domain.dto;

public record WebAuthnLoginOptionsRequest(
		/** Email lần đăng nhập trước nếu app có lưu. Backend dùng nó để điền danh sách allowCredentials. */
		String email
) {}

