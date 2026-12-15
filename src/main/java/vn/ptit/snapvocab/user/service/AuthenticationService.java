package vn.ptit.snapvocab.user.service;


import jakarta.mail.MessagingException;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import vn.ptit.snapvocab.user.domain.Authority;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.domain.dto.auth.ForgotPasswordRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.RefreshTokenRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestLoginDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestRegisterDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.ResendCodeRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.ResetPasswordRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseLoginDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.ResponseRegisterDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.VerifyMailRequest;
import vn.ptit.snapvocab.user.domain.dto.auth.VerifyResetCodeRequest;
import vn.ptit.snapvocab.webauthn.repository.WebAuthnCredentialRepository;
import vn.ptit.snapvocab.webauthn.service.BiometricAuthService;
import vn.ptit.snapvocab.user.domain.dto.user.ChangePasswordRequest;
import vn.ptit.snapvocab.user.domain.dto.user.UserDTO;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.user.domain.mapper.UserMapper;
import vn.ptit.snapvocab.user.repository.AuthorityRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.security.DomainUserDetailsService.UserWithId;
import vn.ptit.snapvocab.security.SecurityAuditLogger;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.common.constant.OtpPurpose;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.ResourceAlreadyExistException;
import vn.ptit.snapvocab.common.exception.UserNotActivatedException;
import vn.ptit.snapvocab.vocab.service.CollectionService;

/**
 * Điều phối đăng ký, xác minh email, đăng nhập, refresh token và đổi mật khẩu.
 * Passkey và xác thực thiết bị dùng chung bước cấp token của service này.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthenticationService {

	private final RefreshTokenService refreshTokenService;
	private final OTPService otpService;
	private final UserRepository userRepository;
	private final SecurityAuditLogger securityAuditLogger;

	private final AuthenticationManagerBuilder authenticationManagerBuilder;
	private final UserMapper userMapper;
	private final JwtEncoder jwtEncoder;
	private final AuthorityRepository authorityRepository;
	private final MailService mailService;
	private final PasswordEncoder passwordEncoder;
	private final AvatarUrlService avatarUrlService;
	private final WebAuthnCredentialRepository webAuthnCredentialRepository;
	private final CollectionService collectionService;
	@Value("${jwt.access-expiration:900}")
	private long accessTokenValidityInSeconds;

	/** Xác thực email và mật khẩu rồi cấp access token và refresh token. */
	public ResponseLoginDTO login(RequestLoginDTO requestLoginDTO) {
		// Spring Security kiểm tra email và mật khẩu trước, rồi service lấy hồ sơ user để cấp token.
		log.info("Login attempt");

		UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
				requestLoginDTO.getEmail(),
				requestLoginDTO.getPassword()
		);

		Authentication authentication;
		try {
			authentication = authenticationManagerBuilder.getObject()
					.authenticate(authenticationToken);
		} catch (AuthenticationException e) {
			securityAuditLogger.failure(
					"LOGIN", requestLoginDTO.getEmail(), "INVALID_CREDENTIALS");
			throw e;
		}
		SecurityContextHolder.getContext().setAuthentication(authentication);

		Optional<User> userOptional = this.userRepository.findOneByEmailIgnoreCase(
				requestLoginDTO.getEmail());

		if (userOptional.isEmpty()) {
			securityAuditLogger.failure(
					"LOGIN", requestLoginDTO.getEmail(), "USER_NOT_FOUND_AFTER_AUTHENTICATION");
			throw new BadRequestAlertException(
					"User with username " + requestLoginDTO.getEmail() + " was not found");
		}

		User user = userOptional.get();
		ResponseLoginDTO response = generateAuthResponse(user);
		securityAuditLogger.success("LOGIN", user.getId());
		return response;
	}

	/** Cấp access token và refresh token cho user đã được xác thực, ví dụ qua passkey. */
	public ResponseLoginDTO issueTokensForAuthenticatedUser(User user) {
		return generateAuthResponse(user);
	}

	/** Login, xác minh email, refresh và WebAuthn đều kiểm tra trạng thái khóa tài khoản tại đây trước khi cấp token. */
	private ResponseLoginDTO generateAuthResponse(User user) {
		if (user.getBannedAt() != null) {
			securityAuditLogger.failure("TOKEN_ISSUE", user.getEmail(), "USER_BANNED");
			throw new UserNotActivatedException("USER_BANNED");
		}
		Collection<GrantedAuthority> authorities = user.getAuthorities().stream()
				.map(auth -> new SimpleGrantedAuthority(
						auth.getName())).collect(Collectors.toUnmodifiableList());
		Authentication authentication = new UsernamePasswordAuthenticationToken(
				UserWithId.fromUser(user),
				null,
				authorities
		);

		String accessToken = createToken(authentication);
		String refreshToken = refreshTokenService.createRefreshToken(user.getEmail());

		UserDTO userDTO = userMapper.toDto(user);
		// Đổi object key ảnh đại diện thành URL để app có thể tải ảnh.
		userDTO.setAvatarUrl(avatarUrlService.resolve(user.getAvatarUrl()));

		return ResponseLoginDTO.builder()
				.accessToken(accessToken)
				.refreshToken(refreshToken)
				.userDTO(userDTO)
				.build();
	}

	/** Tạo access token chứa email, thời hạn, quyền và userId khi principal có ID. */
	public String createToken(Authentication authentication) {
		String authorities = authentication.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority).collect(
						Collectors.joining(" "));

		Instant validity = Instant.now().plus(this.accessTokenValidityInSeconds, ChronoUnit.SECONDS);

		JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
				.issuedAt(Instant.now())
				.expiresAt(validity)
				.subject(authentication.getName())
				.claim(SecurityUtils.AUTHORITIES_CLAIM, authorities);

		if (authentication.getPrincipal() instanceof UserWithId user) {
			builder.claim(SecurityUtils.USER_ID_CLAIM, user.getId());
		}

		JwsHeader jwsHeader = JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build();
		return this.jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, builder.build()))
				.getTokenValue();
	}

	/** Tạo hoặc chuẩn bị tài khoản chờ xác minh và gửi mã xác minh email. */
	@Transactional
	public ResponseRegisterDTO register(RequestRegisterDTO requestRegisterDTO) {
		log.debug("Registration attempt");

		if (userRepository.existsByEmail(requestRegisterDTO.getEmail())) {
			securityAuditLogger.failure(
					"REGISTRATION", requestRegisterDTO.getEmail(), "ACCOUNT_ALREADY_EXISTS");
			throw new ResourceAlreadyExistException(
					"User with email " + requestRegisterDTO.getEmail() + " already existed");
		}

		Authority userAuthority = authorityRepository.findById(AuthoritiesConstants.USER).orElseThrow();

		User u = User.builder()
				.exp(0L)
				.coin(0L)
				.streakDays(0)
				.activated(false)
				.email(requestRegisterDTO.getEmail())
				.authorities(Set.of(userAuthority))
				.firstName(requestRegisterDTO.getFirstName())
				.lastName(requestRegisterDTO.getLastName())
				.password(passwordEncoder.encode(requestRegisterDTO.getPassword()))
				.build();

		User createdUser = userRepository.save(u);
		collectionService.ensureDefaultUserCollection(createdUser);

		ResponseRegisterDTO responseRegisterDTO = ResponseRegisterDTO.builder()
				.isActivated(createdUser.isActivated())
				.lastName(createdUser.getLastName())
				.firstName(createdUser.getFirstName())
				.email(createdUser.getEmail())
				.exp(createdUser.getExp())
				.coin(createdUser.getCoin())
				.streakDays(createdUser.getStreakDays())
				.createdAt(createdUser.getCreatedAt())
				.build();

		log.debug("Creating registration verification code");
		String code = otpService.saveOtp(createdUser.getEmail(), OtpPurpose.SIGNUP_VERIFY);
		try {
			mailService.sendVerificationEmail(createdUser.getEmail(), code, Duration.ofMinutes(5));
		} catch (MessagingException e) {
			log.warn("Failed to send registration verification email: {}", e.getMessage());
			securityAuditLogger.failure(
					"REGISTRATION_EMAIL_DELIVERY", createdUser.getEmail(), "EMAIL_DELIVERY_FAILED");
		}

		securityAuditLogger.success("REGISTRATION", createdUser.getId());

		return responseRegisterDTO;
	}

	/** Xác minh mã email, kích hoạt tài khoản và cấp token cho phiên đầu tiên. */
	@Transactional
	public ResponseLoginDTO verifyCode(VerifyMailRequest verifyMailRequest) {
		boolean valid = this.otpService.verifyOtp(verifyMailRequest.getEmail(),
				verifyMailRequest.getCode(), OtpPurpose.SIGNUP_VERIFY);

		if (!valid) {
			securityAuditLogger.failure(
					"EMAIL_VERIFICATION", verifyMailRequest.getEmail(), "INVALID_OR_EXPIRED_CODE");
			throw new BadRequestAlertException("Verify code is invalid or has expired.");
		}

		User u = this.userRepository.findOneByEmailIgnoreCase(verifyMailRequest.getEmail())
				.orElseThrow(() -> {
					securityAuditLogger.failure(
							"EMAIL_VERIFICATION", verifyMailRequest.getEmail(), "USER_NOT_FOUND");
					return new UsernameNotFoundException(
							"User " + verifyMailRequest.getEmail() + " not found");
				});

		u.setActivated(true);
		this.userRepository.save(u);
		collectionService.ensureDefaultUserCollection(u);

		ResponseLoginDTO response = this.generateAuthResponse(u);
		securityAuditLogger.success("EMAIL_VERIFICATION", u.getId());
		return response;
	}

	/** Gửi lại mã xác minh email theo điều kiện và giới hạn gửi của tài khoản. */
	public void resendCode(ResendCodeRequest resendCodeRequest) {
		User u = this.userRepository.findOneByEmailIgnoreCase(resendCodeRequest.email())
				.orElseThrow(() -> {
					securityAuditLogger.failure(
							"VERIFICATION_CODE_RESEND", resendCodeRequest.email(), "USER_NOT_FOUND");
					return new UsernameNotFoundException(
							"User " + resendCodeRequest.email() + " not found");
				});

		if (u.isActivated()) {
			securityAuditLogger.failure(
					"VERIFICATION_CODE_RESEND", u.getEmail(), "ACCOUNT_ALREADY_ACTIVATED");
			throw new BadRequestAlertException("User " + resendCodeRequest.email() + " was activated");
		}

		String code = otpService.saveOtp(resendCodeRequest.email(), OtpPurpose.SIGNUP_VERIFY);

		try {
			this.mailService.sendVerificationEmail(resendCodeRequest.email(), code,
					Duration.ofMinutes(5));
		} catch (MessagingException e) {
			log.warn("Failed to resend registration verification email: {}", e.getMessage());
			securityAuditLogger.failure(
					"VERIFICATION_CODE_EMAIL_DELIVERY", u.getEmail(), "EMAIL_DELIVERY_FAILED");
		}

		securityAuditLogger.success("VERIFICATION_CODE_RESEND", u.getId());
	}

	/** Bắt đầu luồng khôi phục mật khẩu bằng mã xác minh email. */
	public void forgotPassword(ForgotPasswordRequest forgotPasswordRequest) {
		log.debug("Forgot-password request");

		User u = userRepository.findOneByEmailIgnoreCase(forgotPasswordRequest.email())
				.orElseThrow(() -> {
					securityAuditLogger.failure(
							"PASSWORD_RESET_REQUEST", forgotPasswordRequest.email(), "USER_NOT_FOUND");
					return new UsernameNotFoundException(
							"User " + forgotPasswordRequest.email() + " not found");
				});

		if (!u.isActivated()) {
			securityAuditLogger.failure(
					"PASSWORD_RESET_REQUEST", u.getEmail(), "ACCOUNT_NOT_ACTIVATED");
			throw new BadRequestAlertException(
					"User " + forgotPasswordRequest.email() + " has not been activated");
		}

		String code = otpService.saveOtp(forgotPasswordRequest.email(), OtpPurpose.FORGOT_PASSWORD);

		try {
			mailService.sendPasswordResetEmail(forgotPasswordRequest.email(), code,
					Duration.ofMinutes(5));
		} catch (MessagingException e) {
			log.warn("Failed to send password reset email: {}", e.getMessage());
			securityAuditLogger.failure(
					"PASSWORD_RESET_EMAIL_DELIVERY", u.getEmail(), "EMAIL_DELIVERY_FAILED");
		}

		securityAuditLogger.success("PASSWORD_RESET_REQUEST", u.getId());
	}

	/** Dùng chung lỗi cho mã đặt mật khẩu sai, hết hạn hoặc bị khóa vì nhập sai quá nhiều. */
	public static final String INVALID_RESET_CODE = "INVALID_OR_EXPIRED_CODE";

	/** Kiểm tra mã trước khi app mở bước nhập mật khẩu. Bước resetPassword mới tiêu thụ mã hợp lệ. */
	public void verifyResetCode(VerifyResetCodeRequest request) {
		if (!otpService.checkOtp(request.email(), request.code(), OtpPurpose.FORGOT_PASSWORD)) {
			securityAuditLogger.failure("PASSWORD_RESET_CODE_CHECK", request.email(), INVALID_RESET_CODE);
			throw new BadRequestAlertException(INVALID_RESET_CODE);
		}
	}

	/** Tiêu thụ mã đặt lại mật khẩu, cập nhật mật khẩu và thu hồi phiên cũ. */
	@Transactional
	public void resetPassword(ResetPasswordRequest resetPasswordRequest) {
		log.info("Reset password attempt");

		boolean valid = otpService.verifyOtp(resetPasswordRequest.email(),
				resetPasswordRequest.code(), OtpPurpose.FORGOT_PASSWORD);

		if (!valid) {
			securityAuditLogger.failure(
					"PASSWORD_RESET", resetPasswordRequest.email(), "INVALID_OR_EXPIRED_CODE");
			throw new BadRequestAlertException(INVALID_RESET_CODE);
		}

		User u = userRepository.findOneByEmailIgnoreCase(resetPasswordRequest.email())
				.orElseThrow(() -> {
					securityAuditLogger.failure(
							"PASSWORD_RESET", resetPasswordRequest.email(), "USER_NOT_FOUND");
					return new UsernameNotFoundException(
							"User " + resetPasswordRequest.email() + " not found");
				});

		u.setPassword(passwordEncoder.encode(resetPasswordRequest.newPassword()));
		userRepository.save(u);
		refreshTokenService.revokeAllTokens(u.getEmail()); // Kết thúc các phiên đã mở trước khi đặt lại mật khẩu.
		revokeFingerprintDevices(u.getId());
		securityAuditLogger.success("PASSWORD_RESET", u.getId());
	}

	/** Kiểm tra và thu hồi refresh token cũ trước khi cấp một cặp token mới. */
	public ResponseLoginDTO refreshToken(RefreshTokenRequest refreshTokenRequest) {
		// Lấy username từ refresh token còn hiệu lực, thu hồi token cũ rồi cấp cặp token mới.
		String username;
		try {
			username = this.refreshTokenService.getUsernameFromToken(
					refreshTokenRequest.refreshToken());
		} catch (BadRequestAlertException e) {
			securityAuditLogger.failure(
					"REFRESH_TOKEN_ROTATION", null, "INVALID_OR_EXPIRED_TOKEN");
			throw e;
		}

		this.refreshTokenService.revokeToken(refreshTokenRequest.refreshToken());

		User u = this.userRepository.findOneByEmailIgnoreCase(username).orElseThrow(() -> {
			securityAuditLogger.failure(
					"REFRESH_TOKEN_ROTATION", username, "USER_NOT_FOUND");
			return new UsernameNotFoundException(
					"User with email " + username + " was not found");
		});

		ResponseLoginDTO response = generateAuthResponse(u);
		securityAuditLogger.success("REFRESH_TOKEN_ROTATION", u.getId());
		return response;
	}

	/** Đăng xuất thiết bị hiện tại bằng cách thu hồi refresh token do app gửi. */
	public void logout(String refreshToken) {
		refreshTokenService.revokeToken(refreshToken);
	}

	/**
	 * Đổi mật khẩu cho người đang đăng nhập và kết thúc các phiên cũ. Cấp cặp token mới cho thiết bị hiện tại.
	 */
	@Transactional
	public ResponseLoginDTO changePassword(String email, ChangePasswordRequest request) {
		User user = userRepository.findOneWithAuthoritiesByEmailIgnoreCase(email)
				.orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));

		if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
			securityAuditLogger.failure("CHANGE_PASSWORD", email, "INVALID_CURRENT_PASSWORD");
			throw new BadRequestAlertException("Current password is incorrect");
		}
		if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
			throw new BadRequestAlertException("New password must differ from the current one");
		}

		user.setPassword(passwordEncoder.encode(request.newPassword()));
		userRepository.save(user);

		refreshTokenService.revokeAllTokens(email);
		revokeFingerprintDevices(user.getId());
		ResponseLoginDTO response = generateAuthResponse(user);
		securityAuditLogger.success("CHANGE_PASSWORD", user.getId());
		return response;
	}

	/**
	 * Thu hồi token đăng nhập sinh trắc học khi user đổi hoặc đặt lại mật khẩu. User có thể bật lại trong Cài đặt.
	 */
	private void revokeFingerprintDevices(Long userId) {
		long revoked = webAuthnCredentialRepository.deleteByUserIdAndTransports(userId, BiometricAuthService.BIOMETRIC_TRANSPORT);
		if (revoked > 0) {
			securityAuditLogger.success("BIOMETRIC_REVOKED_ON_PASSWORD_CHANGE", userId);
		}
	}
}
