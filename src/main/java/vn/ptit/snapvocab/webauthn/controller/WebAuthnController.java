package vn.ptit.snapvocab.webauthn.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseLoginDTO;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnCredentialResponse;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginOptionsRequest;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginOptionsResponse;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginVerifyRequest;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnRegisterOptionsResponse;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnRegisterVerifyRequest;
import vn.ptit.snapvocab.webauthn.service.WebAuthnAuthenticationService;
import vn.ptit.snapvocab.webauthn.service.WebAuthnRegistrationService;

/** Điểm vào đăng ký passkey, đăng nhập theo challenge và quản lý credential. */
@RestController
@RequestMapping("/api/auth/webauthn")
@RequiredArgsConstructor
@Slf4j
public class WebAuthnController {

	private final WebAuthnRegistrationService registrationService;
	private final WebAuthnAuthenticationService authenticationService;

	/** Phát thông số và challenge đăng ký cho user đang đăng nhập. */
	@PostMapping("/register/options")
	public ResponseEntity<WebAuthnRegisterOptionsResponse> registerOptions() {
		log.info("POST /api/auth/webauthn/register/options");
		String email = requireCurrentUserEmail();
		return ResponseEntity.ok(registrationService.createRegistrationOptions(email));
	}

	/** Kiểm tra phản hồi đăng ký rồi gắn credential của thiết bị với user hiện tại. */
	@PostMapping("/register/verify")
	public ResponseEntity<WebAuthnCredentialResponse> registerVerify(
			@Valid @RequestBody WebAuthnRegisterVerifyRequest request) {
		log.info("POST /api/auth/webauthn/register/verify");
		String email = requireCurrentUserEmail();
		return ResponseEntity.ok(registrationService.verifyRegistration(email, request));
	}

	/** Bắt đầu đăng nhập passkey và trả challenge để thiết bị ký dữ liệu. */
	@PostMapping("/login/options")
	public ResponseEntity<WebAuthnLoginOptionsResponse> loginOptions(
			@RequestBody(required = false) WebAuthnLoginOptionsRequest request) {
		log.info("POST /api/auth/webauthn/login/options");
		return ResponseEntity.ok(authenticationService.createLoginOptions(request));
	}

	/** Xác minh phản hồi đã ký và trả cặp token đăng nhập. */
	@PostMapping("/login/verify")
	public ResponseEntity<ResponseLoginDTO> loginVerify(
			@Valid @RequestBody WebAuthnLoginVerifyRequest request) {
		log.info("POST /api/auth/webauthn/login/verify");
		return ResponseEntity.ok(authenticationService.verifyLogin(request));
	}

	/** Liệt kê credential thuộc người đang đăng nhập để họ quản lý thiết bị. */
	@GetMapping("/credentials")
	public ResponseEntity<List<WebAuthnCredentialResponse>> listCredentials() {
		log.info("GET /api/auth/webauthn/credentials");
		String email = requireCurrentUserEmail();
		return ResponseEntity.ok(registrationService.listCredentials(email));
	}

	/** Thu hồi credential theo ID bản ghi sau khi kiểm tra quyền sở hữu. */
	@DeleteMapping("/credentials/{id}")
	public ResponseEntity<Void> deleteCredential(@PathVariable Long id) {
		log.info("DELETE /api/auth/webauthn/credentials/{}", id);
		String email = requireCurrentUserEmail();
		registrationService.deleteCredential(email, id);
		return ResponseEntity.noContent().build();
	}

	private String requireCurrentUserEmail() {
		return SecurityUtils.getCurrentUserLogin()
				.orElseThrow(() -> new ResourceNotFoundException("Not authenticated"));
	}
}

