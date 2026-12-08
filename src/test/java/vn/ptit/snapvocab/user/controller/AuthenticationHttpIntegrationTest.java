package vn.ptit.snapvocab.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.ptit.snapvocab.common.constant.OtpPurpose;
import vn.ptit.snapvocab.support.LocalDatabaseGuard;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.user.service.MailService;
import vn.ptit.snapvocab.user.service.OTPService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.jpa.hibernate.ddl-auto=update")
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
class AuthenticationHttpIntegrationTest {

	private static final String PASSWORD = "Test-password-123";
	private static final String OTP = "123456";

	@MockitoBean private MinioClient minioClient;
	@MockitoBean private RedissonClient redissonClient;
	@MockitoBean private CacheManager cacheManager;
	@MockitoBean private OTPService otpService;
	@MockitoBean private MailService mailService;

	@LocalServerPort private int port;
	@Autowired private JdbcTemplate jdbc;
	@Autowired private UserRepository users;
	@Autowired private PasswordEncoder passwordEncoder;

	private final String email = "auth-it-" + UUID.randomUUID() + "@example.test";
	private final HttpClient http = HttpClient.newHttpClient();
	private final ObjectMapper json = new ObjectMapper();

	@BeforeEach
	void setUp() {
		jdbc.update("INSERT IGNORE INTO authorities (name) VALUES ('ROLE_USER')");
	}

	@AfterEach
	void removeTestUser() {
		users.findOneByEmailIgnoreCase(email).ifPresent(user -> {
			jdbc.update("DELETE FROM collections WHERE owner_id = ?", user.getId());
			users.deleteById(user.getId());
		});
	}

	@Test
	@SuppressWarnings("unchecked")
	void registrationVerificationAndLoginPersistTheLearnerAndIssueTokens() throws Exception {
		when(otpService.saveOtp(email, OtpPurpose.SIGNUP_VERIFY)).thenReturn(OTP);
		when(otpService.verifyOtp(email, OTP, OtpPurpose.SIGNUP_VERIFY)).thenReturn(true);
		RBucket<String> refreshToken = mock(RBucket.class);
		when(redissonClient.<String>getBucket(anyString())).thenReturn(refreshToken);

		post("register", registration(), 200);
		User learner = users.findOneByEmailIgnoreCase(email).orElseThrow();
		assertThat(learner.isActivated()).isFalse();
		assertThat(passwordEncoder.matches(PASSWORD, learner.getPassword())).isTrue();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM collections WHERE owner_id = ?", Integer.class,
				learner.getId())).isEqualTo(1);
		verify(mailService).sendVerificationEmail(email, OTP, Duration.ofMinutes(5));

		post("login", Map.of("email", email, "password", PASSWORD), 401);
		post("verify", Map.of("email", email, "code", "999999"), 400);
		assertThat(users.findOneByEmailIgnoreCase(email).orElseThrow().isActivated()).isFalse();

		JsonNode verified = post("verify", Map.of("email", email, "code", OTP), 200).path("data");
		assertThat(verified.path("access_token").asText()).isNotBlank();
		assertThat(users.findOneByEmailIgnoreCase(email).orElseThrow().isActivated()).isTrue();
		JsonNode login = post("login", Map.of("email", email, "password", PASSWORD), 200).path("data");
		assertThat(login.path("access_token").asText()).isNotBlank();
		assertThat(login.path("refresh_token").asText()).isNotBlank();
	}

	@Test
	void duplicateRegistrationReturnsConflictWithoutSendingAnotherEmail() throws Exception {
		when(otpService.saveOtp(email, OtpPurpose.SIGNUP_VERIFY)).thenReturn(OTP);

		post("register", registration(), 200);
		post("register", registration(), 409);

		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email))
				.isEqualTo(1);
		verify(mailService, times(1)).sendVerificationEmail(email, OTP, Duration.ofMinutes(5));
	}

	@Test
	void incorrectPasswordIsRejectedOverHttpForAnActivatedLearner() throws Exception {
		users.save(User.builder().email(email).password(passwordEncoder.encode(PASSWORD))
				.firstName("Test").lastName("Learner").activated(true).build());

		JsonNode rejected = post("login", Map.of("email", email, "password", "wrong-password"), 401);

		assertThat(rejected.path("data").isMissingNode() || rejected.path("data").isNull()).isTrue();
	}

	private Map<String, String> registration() {
		return Map.of("email", email, "password", PASSWORD, "firstName", "Test", "lastName", "Learner");
	}

	private JsonNode post(String path, Map<String, String> body, int expectedStatus) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/" + path))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
				.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		assertThat(response.statusCode()).as("POST /api/auth/%s", path).isEqualTo(expectedStatus);
		return json.readTree(response.body());
	}
}
