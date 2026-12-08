package vn.ptit.snapvocab.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import vn.ptit.snapvocab.common.constant.OtpPurpose;
import vn.ptit.snapvocab.common.exception.ResourceAlreadyExistException;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.security.SecurityAuditLogger;
import vn.ptit.snapvocab.user.domain.Authority;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestLoginDTO;
import vn.ptit.snapvocab.user.domain.dto.auth.RequestRegisterDTO;
import vn.ptit.snapvocab.user.domain.mapper.UserMapper;
import vn.ptit.snapvocab.user.repository.AuthorityRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.service.CollectionService;
import vn.ptit.snapvocab.webauthn.repository.WebAuthnCredentialRepository;

@ExtendWith(MockitoExtension.class)
class AuthenticationServiceTest {

	private static final String EMAIL = "learner@example.test";
	private static final String PASSWORD = "Test-password-123";
	private static final String OTP = "123456";

	@Mock private RefreshTokenService refreshTokenService;
	@Mock private OTPService otpService;
	@Mock private UserRepository userRepository;
	@Mock private SecurityAuditLogger securityAuditLogger;
	@Mock private AuthenticationManagerBuilder authenticationManagerBuilder;
	@Mock private AuthenticationManager authenticationManager;
	@Mock private UserMapper userMapper;
	@Mock private JwtEncoder jwtEncoder;
	@Mock private AuthorityRepository authorityRepository;
	@Mock private MailService mailService;
	@Mock private PasswordEncoder passwordEncoder;
	@Mock private AvatarUrlService avatarUrlService;
	@Mock private WebAuthnCredentialRepository webAuthnCredentialRepository;
	@Mock private CollectionService collectionService;

	@InjectMocks private AuthenticationService service;

	@Test
	void registersAnInactiveLearnerWithAnEncodedPasswordAndRequestsOtpDelivery() throws Exception {
		Authority role = new Authority(AuthoritiesConstants.USER);
		when(authorityRepository.findById(AuthoritiesConstants.USER)).thenReturn(Optional.of(role));
		when(passwordEncoder.encode(PASSWORD)).thenReturn("encoded-password");
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(otpService.saveOtp(EMAIL, OtpPurpose.SIGNUP_VERIFY)).thenReturn(OTP);

		var result = service.register(registration());

		ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(saved.capture());
		assertThat(saved.getValue().getPassword()).isEqualTo("encoded-password");
		assertThat(saved.getValue().getAuthorities()).containsExactly(role);
		assertThat(result.getEmail()).isEqualTo(EMAIL);
		assertThat(result.isActivated()).isFalse();
		verify(collectionService).ensureDefaultUserCollection(saved.getValue());
		verify(mailService).sendVerificationEmail(EMAIL, OTP, Duration.ofMinutes(5));
	}

	@Test
	void duplicateEmailDoesNotCreateAnAccountOrSendAnotherOtp() {
		when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

		assertThatThrownBy(() -> service.register(registration()))
				.isInstanceOf(ResourceAlreadyExistException.class);

		verify(userRepository).existsByEmail(EMAIL);
		verifyNoInteractions(otpService, mailService, collectionService, passwordEncoder);
	}

	@Test
	void rejectedCredentialsNeverReachTokenIssuance() {
		when(authenticationManagerBuilder.getObject()).thenReturn(authenticationManager);
		when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

		assertThatThrownBy(() -> service.login(new RequestLoginDTO(EMAIL, "wrong-password")))
				.isInstanceOf(BadCredentialsException.class);

		verify(securityAuditLogger).failure("LOGIN", EMAIL, "INVALID_CREDENTIALS");
		verifyNoInteractions(userRepository, jwtEncoder, refreshTokenService);
	}

	private RequestRegisterDTO registration() {
		return new RequestRegisterDTO(EMAIL, "Test", "Learner", PASSWORD);
	}
}
