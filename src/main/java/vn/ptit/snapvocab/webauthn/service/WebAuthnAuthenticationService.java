package vn.ptit.snapvocab.webauthn.service;

import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.exception.DataConversionException;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecord;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.COSEKey;
import com.webauthn4j.server.ServerProperty;
import com.webauthn4j.verifier.exception.VerificationException;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.UserNotActivatedException;
import vn.ptit.snapvocab.security.SecurityAuditLogger;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseLoginDTO;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.user.service.AuthenticationService;
import vn.ptit.snapvocab.webauthn.config.WebAuthnProperties;
import vn.ptit.snapvocab.webauthn.domain.WebAuthnCredential;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginOptionsRequest;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginOptionsResponse;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginOptionsResponse.PublicKeyRequestOptions;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnLoginVerifyRequest;
import vn.ptit.snapvocab.webauthn.domain.dto.WebAuthnRegisterOptionsResponse.PublicKeyCredentialDescriptorDTO;
import vn.ptit.snapvocab.webauthn.repository.WebAuthnCredentialRepository;
import vn.ptit.snapvocab.webauthn.service.WebAuthnChallengeService.LoginChallenge;

/** Xác thực passkey theo hai bước. Phát challenge qua options, sau đó xác minh assertion để cấp token. */
@Service
@RequiredArgsConstructor
@Slf4j
public class WebAuthnAuthenticationService {

	private final UserRepository userRepository;
	private final WebAuthnCredentialRepository credentialRepository;
	private final WebAuthnChallengeService challengeService;
	private final AuthenticationService authenticationService;
	private final WebAuthnProperties properties;
	private final WebAuthnManager webAuthnManager;
	private final ObjectConverter objectConverter;
	private final SecurityAuditLogger securityAuditLogger;

	/**
	 * Bước 1: tạo challenge dùng một lần và trả challengeId để bước verify tra lại trong Redis.
	 * Nếu client gửi email, service dùng nó để gợi ý credential qua allowCredentials.
	 */
	@Transactional(readOnly = true)
	public WebAuthnLoginOptionsResponse createLoginOptions(WebAuthnLoginOptionsRequest request) {
		LoginChallenge loginChallenge = challengeService.createLoginChallenge();
		List<PublicKeyCredentialDescriptorDTO> allowCredentials = resolveAllowedCredentials(request);

		return new WebAuthnLoginOptionsResponse(
				loginChallenge.challengeId(),
				new PublicKeyRequestOptions(
						loginChallenge.challenge(),
						properties.getTimeoutMs(),
						properties.getRpId(),
						allowCredentials,
						WebAuthnSupport.userVerificationRequirement(properties)
				)
		);
	}

	/**
	 * Bước 2: dùng challengeId để lấy challenge, dùng credential ID để lấy user và public key.
	 * Xác minh chữ ký, cập nhật thông tin sử dụng và gọi AuthenticationService để cấp token.
	 * Ví dụ challengeId L1 trỏ đến challenge dùng một lần trong Redis, còn credential K1 trỏ đến public key trong DB.
	 * Một lần xác minh lấy và xóa L1. Lần thử tiếp theo cần xin challenge mới.
	 */
	@Transactional
	public ResponseLoginDTO verifyLogin(WebAuthnLoginVerifyRequest request) {
		// challengeId dùng để tra và xóa challenge trong Redis. request.id() bên dưới là ID credential trong DB.
		String expectedChallenge = challengeService.consumeLoginChallenge(request.challengeId());
		WebAuthnCredential credential = loadCredential(request.id());
		User user = credential.getUser();

		// Kiểm tra quyền đăng nhập và chủ credential trước khi xác minh chữ ký.
		validateAccountAndHandle(user, credential, request.response().userHandle());
		AuthenticationData authData = verifyAssertion(user, credential, request, expectedChallenge);
		recordSuccessfulUse(credential, authData);

		// Đi vào luồng cấp JWT và refresh token chung sau khi WebAuthn xác thực xong.
		ResponseLoginDTO response = authenticationService.issueTokensForAuthenticatedUser(user);
		securityAuditLogger.success("WEBAUTHN_LOGIN", user.getId());
		return response;
	}

	/** Tạo danh sách credential gợi ý khi app gửi email của tài khoản còn hoạt động. */
	private List<PublicKeyCredentialDescriptorDTO> resolveAllowedCredentials(WebAuthnLoginOptionsRequest request) {
		if (request == null || request.email() == null || request.email().isBlank()) {
			return List.of();
		}
		return userRepository.findOneByEmailIgnoreCase(request.email().trim())
				.filter(user -> user.isActivated() && user.getBannedAt() == null)
				.map(user -> credentialRepository.findAllByUserIdOrderByCreatedAtDesc(user.getId())
						.stream()
						.map(cred -> new PublicKeyCredentialDescriptorDTO(
								"public-key",
								cred.getCredentialId(),
								WebAuthnSupport.parseTransports(cred.getTransports())
						))
						.toList())
				.orElse(List.of());
	}

	/** Tìm credential theo ID từ assertion cùng tài khoản và quyền cần để cấp token. */
	private WebAuthnCredential loadCredential(String credentialId) {
		return credentialRepository.findWithUserAndAuthoritiesByCredentialId(credentialId)
				.orElseThrow(() -> {
					securityAuditLogger.failure("WEBAUTHN_LOGIN", null, "UNKNOWN_CREDENTIAL");
					return new BadRequestAlertException("Unknown passkey credential");
				});
	}

	/** Kiểm tra tài khoản còn hoạt động và đối chiếu userHandle nếu client gửi. */
	private void validateAccountAndHandle(User user, WebAuthnCredential credential, String submittedUserHandle) {
		if (user.getBannedAt() != null) {
			securityAuditLogger.failure("WEBAUTHN_LOGIN", user.getEmail(), "USER_BANNED");
			throw new UserNotActivatedException("USER_BANNED");
		}
		if (!user.isActivated()) {
			securityAuditLogger.failure("WEBAUTHN_LOGIN", user.getEmail(), "ACCOUNT_NOT_ACTIVATED");
			throw new UserNotActivatedException("User is not activated");
		}
		if (submittedUserHandle != null && !submittedUserHandle.isBlank()
				&& !submittedUserHandle.equals(credential.getUserHandle())) {
			securityAuditLogger.failure("WEBAUTHN_LOGIN", user.getEmail(), "USER_HANDLE_MISMATCH");
			throw new BadRequestAlertException("User handle does not match credential owner");
		}
	}

	/** Giải mã dữ liệu phía client, dựng thông tin mong đợi rồi giao việc kiểm tra chữ ký cho WebAuthn4J. */
	private AuthenticationData verifyAssertion(
			User user,
			WebAuthnCredential credential,
			WebAuthnLoginVerifyRequest request,
			String expectedChallenge
	) {
		byte[] credentialIdBytes = WebAuthnSupport.decodeBase64Url(request.id(), "id");
		byte[] clientDataJSON = WebAuthnSupport.decodeBase64Url(request.response().clientDataJSON(), "clientDataJSON");
		byte[] authenticatorData = WebAuthnSupport.decodeBase64Url(
				request.response().authenticatorData(), "authenticatorData");
		byte[] signature = WebAuthnSupport.decodeBase64Url(request.response().signature(), "signature");
		String submittedUserHandle = request.response().userHandle();
		byte[] userHandleBytes = (submittedUserHandle == null || submittedUserHandle.isBlank())
				? null
				: WebAuthnSupport.decodeBase64Url(submittedUserHandle, "userHandle");

		CredentialRecord credentialRecord = toCredentialRecord(credential, credentialIdBytes);
		// Đưa challenge, RP ID và origin được backend chấp nhận vào dữ liệu dùng để đối chiếu assertion.
		ServerProperty serverProperty = WebAuthnSupport.buildServerProperty(properties, expectedChallenge);
		AuthenticationRequest authRequest = new AuthenticationRequest(
				credentialIdBytes, userHandleBytes, authenticatorData, clientDataJSON, null, signature);
		AuthenticationParameters authParams = new AuthenticationParameters(
				serverProperty, credentialRecord, List.of(credentialIdBytes),
				properties.isRequireUserVerification(), true);

		try {
			return webAuthnManager.verify(authRequest, authParams);
		} catch (DataConversionException | VerificationException e) {
			log.warn("WebAuthn login verification failed for userId={}: {}", user.getId(), e.getMessage());
			securityAuditLogger.failure("WEBAUTHN_LOGIN", user.getEmail(), "INVALID_ASSERTION");
			throw new BadRequestAlertException("Invalid WebAuthn login assertion: " + e.getMessage());
		}
	}

	/** Dựng bản ghi cho WebAuthn4J từ public key COSE, thông tin backup và bộ đếm đã lưu. */
	private CredentialRecord toCredentialRecord(WebAuthnCredential credential, byte[] credentialIdBytes) {
		AttestedCredentialData attestedData = new AttestedCredentialData(
				parseAaguid(credential.getAaguid()),
				credentialIdBytes,
				deserializeCoseKey(credential.getPublicKeyCose())
		);
		return new CredentialRecordImpl(
				null,
				null,
				credential.isBackupEligible(),
				credential.isBackupState(),
				credential.getSignCount(),
				attestedData,
				null,
				null,
				null,
				null
		);
	}

	/** Cập nhật bộ đếm, trạng thái backup và thời điểm dùng sau khi assertion hợp lệ. */
	private void recordSuccessfulUse(WebAuthnCredential credential, AuthenticationData authData) {
		credential.setSignCount(authData.getAuthenticatorData().getSignCount());
		credential.setBackupEligible(authData.getAuthenticatorData().isFlagBE());
		credential.setBackupState(authData.getAuthenticatorData().isFlagBS());
		credential.setLastUsedAt(Instant.now());
		credentialRepository.save(credential);
	}

	/** Đọc public key COSE từ dữ liệu CBOR đã lưu khi đăng ký passkey. */
	private COSEKey deserializeCoseKey(byte[] publicKeyCose) {
		try {
			COSEKey key = objectConverter.getCborConverter().readValue(publicKeyCose, COSEKey.class);
			if (key == null) {
				throw new BadRequestAlertException("Stored credential public key is invalid");
			}
			return key;
		} catch (RuntimeException e) {
			if (e instanceof BadRequestAlertException) {
				throw e;
			}
			throw new BadRequestAlertException("Failed to deserialize stored credential public key");
		}
	}

	/** Đọc mã loại authenticator đã lưu. Dùng AAGUID rỗng khi dữ liệu cũ thiếu hoặc sai định dạng. */
	private AAGUID parseAaguid(String aaguid) {
		if (aaguid == null || aaguid.isBlank()) {
			return AAGUID.ZERO;
		}
		try {
			return new AAGUID(aaguid);
		} catch (IllegalArgumentException e) {
			return AAGUID.ZERO;
		}
	}
}
