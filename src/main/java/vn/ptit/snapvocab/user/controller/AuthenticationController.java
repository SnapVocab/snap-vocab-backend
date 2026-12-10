package vn.ptit.snapvocab.user.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.user.domain.dto.auth.ForgotPasswordRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.RefreshTokenRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestLoginDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestRegisterDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.ResendCodeRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.ResetPasswordRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.VerifyResetCodeRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseLoginDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseRegisterDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.VerifyMailRequest;
import vn.ptit.snapvocab.user.domain.dto.user.ChangePasswordRequest;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.user.service.AuthenticationService;

/** Điểm vào tạo và quản lý tài khoản, xác minh email, phiên đăng nhập và mật khẩu. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthenticationController {
	private final AuthenticationService authenticationService;

	/** Chuyển email và mật khẩu vào luồng xác thực và trả kết quả có cặp token. */
	@PostMapping("/login")
	public ResponseEntity<ResponseLoginDTO> login(
			@Valid @RequestBody RequestLoginDTO requestLoginDTO) {
		log.info("POST /auth/login");

		return ResponseEntity.ok(this.authenticationService.login(requestLoginDTO));
	}

	/** Tạo yêu cầu đăng ký chờ xác minh email. */
	@PostMapping("/register")
	public ResponseEntity<ResponseRegisterDTO> register(
			@Valid @RequestBody RequestRegisterDTO requestRegisterDTO) {
		log.info("POST /auth/register");

		return ResponseEntity.ok(this.authenticationService.register(requestRegisterDTO));
	}

	/** Đối chiếu OTP đăng ký và trả phiên đầu tiên sau khi tài khoản được kích hoạt. */
	@PostMapping("/verify")
	public ResponseEntity<ResponseLoginDTO> verifyCode(
			@Valid @RequestBody VerifyMailRequest verifyMailRequest) {
		log.info("POST /auth/verify");

		return ResponseEntity.ok(this.authenticationService.verifyCode(verifyMailRequest));
	}

	/** Yêu cầu gửi lại OTP xác minh email khi user chưa hoàn tất đăng ký. */
	@PostMapping("/resend-code")
	public ResponseEntity<?> resendCode(@Valid @RequestBody ResendCodeRequest resendCodeRequest) {
		log.info("POST /auth/resend-code");

		this.authenticationService.resendCode(resendCodeRequest);
		return ResponseEntity.ok().build();
	}

	/** Bắt đầu luồng đặt lại mật khẩu và trả phản hồi để app mở bước nhập mã. */
	@PostMapping("/forgot-password")
	public ResponseEntity<?> forgotPassword(
			@Valid @RequestBody ForgotPasswordRequest forgotPasswordRequest) {
		log.info("POST /auth/forgot-password");

		this.authenticationService.forgotPassword(forgotPasswordRequest);
		return ResponseEntity.ok().build();
	}

	/** Kiểm tra mã đặt lại mật khẩu trước khi tiêu thụ. Trả 200 nếu hợp lệ hoặc 400 kèm mã lỗi nếu sai hoặc hết hạn. */
	@PostMapping("/verify-reset-code")
	public ResponseEntity<?> verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request) {
		log.info("POST /auth/verify-reset-code");

		this.authenticationService.verifyResetCode(request);
		return ResponseEntity.ok().build();
	}

	/** Dùng mã xác minh để lưu mật khẩu mới và thu hồi phiên cũ. */
	@PostMapping("/reset-password")
	public ResponseEntity<?> resetPassword(
			@Valid @RequestBody ResetPasswordRequest resetPasswordRequest) {
		log.info("POST /auth/reset-password");

		this.authenticationService.resetPassword(resetPasswordRequest);
		return ResponseEntity.ok().build();
	}

	/** Đổi refresh token còn hiệu lực lấy cặp token mới. */
	@PostMapping("/refresh")
	public ResponseEntity<ResponseLoginDTO> refresh(
			@Valid @RequestBody RefreshTokenRequest refreshTokenRequest) {
		log.info("POST /auth/refresh");

		return ResponseEntity.ok(this.authenticationService.refreshToken(refreshTokenRequest));
	}

	/** Thu hồi refresh token của phiên mà app gửi để kết thúc khả năng làm mới access token. */
	@PostMapping("/logout")
	public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
		log.info("POST /auth/logout");
		this.authenticationService.logout(request.refreshToken());

		return ResponseEntity.noContent().build();
	}

	/** Kết thúc phiên cũ và cấp cặp token mới cho thiết bị đang đổi mật khẩu. */
	@PostMapping("/change-password")
	public ResponseEntity<ResponseLoginDTO> changePassword(
			@Valid @RequestBody ChangePasswordRequest request) {
		log.info("POST /auth/change-password");
		String email = SecurityUtils.getCurrentUserLogin()
				.orElseThrow(() -> new ResourceNotFoundException("Not authenticated"));

		return ResponseEntity.ok(this.authenticationService.changePassword(email, request));
	}
}

