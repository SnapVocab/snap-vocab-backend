package vn.ptit.snapvocab.user.domain.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
		@Email(message = "email is invalid")
		@NotBlank(message = "email must not be blank")
		String email,

		@Size(min = 6, max = 6, message = "code length must be equal to 6")
		@NotBlank(message = "code must not be blank")
		String code,

		// Mật khẩu dài từ 5 đến 60 ký tự, cùng giới hạn với đăng ký và đổi mật khẩu.
		@Size(min = 5, max = 60, message = "password must be between 5 and 60 characters")
		@NotBlank(message = "newPassword must not be blank")
		String newPassword
) {
}

