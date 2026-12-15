package vn.ptit.snapvocab.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;
import vn.ptit.snapvocab.notification.repository.NotificationRepository;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.support.LocalDatabaseGuard;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
class AdminNotificationHttpTest {

	private static final String BASE = "/api/admin/notifications";

	@MockitoBean
	MinioClient minioClient;
	@MockitoBean
	RedissonClient redissonClient;
	@MockitoBean
	CacheManager cacheManager;

	@LocalServerPort
	int port;
	@Autowired
	JwtEncoder jwtEncoder;
	@Autowired
	UserRepository userRepository;
	@Autowired
	NotificationRepository notificationRepository;
	@Autowired
	UserNotificationRepository userNotificationRepository;
	@Autowired
	JdbcTemplate jdbc;

	private final ObjectMapper json = new ObjectMapper();
	private final HttpClient http = HttpClient.newHttpClient();

	private final List<Long> createdUserIds = new ArrayList<>();
	private final List<Long> createdNotificationIds = new ArrayList<>();

	@BeforeEach
	void setUpUsers() {
		// Create 2 activated users and 1 inactive user for testing audience & fan-out
		User u1 = userRepository.save(User.builder()
				.email("learner1_" + System.currentTimeMillis() + "@test.com")
				.firstName("Learner1")
				.password("$2a$10$abcdefghijklmnopqrstuvwxyz012345678901234567890123456")
				.activated(true)
				.build());
		createdUserIds.add(u1.getId());

		User u2 = userRepository.save(User.builder()
				.email("learner2_" + System.currentTimeMillis() + "@test.com")
				.firstName("Learner2")
				.password("$2a$10$abcdefghijklmnopqrstuvwxyz012345678901234567890123456")
				.activated(true)
				.build());
		createdUserIds.add(u2.getId());

		User uInactive = userRepository.save(User.builder()
				.email("inactive_" + System.currentTimeMillis() + "@test.com")
				.firstName("Inactive")
				.password("$2a$10$abcdefghijklmnopqrstuvwxyz012345678901234567890123456")
				.activated(false)
				.build());
		createdUserIds.add(uInactive.getId());
	}

	@AfterEach
	void tearDown() {
		for (Long id : createdNotificationIds) {
			jdbc.update("DELETE FROM user_notifications WHERE notification_id = ?", id);
			jdbc.update("DELETE FROM notifications WHERE id = ?", id);
		}
		for (Long id : createdUserIds) {
			jdbc.update("DELETE FROM user_notifications WHERE user_id = ?", id);
			jdbc.update("DELETE FROM user_settings WHERE user_id = ?", id);
			jdbc.update("DELETE FROM users WHERE id = ?", id);
		}
	}

	@Test
	void audienceCountReturnsOnlyActivatedUsers() throws Exception {
		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE + "/audience-count"))
						.header("Authorization", "Bearer " + adminToken())
						.GET()
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(200);
		JsonNode body = json.readTree(resp.body()).path("data");
		assertThat(body.path("activatedUserCount").asLong()).isGreaterThanOrEqualTo(2);
	}

	@Test
	void routesReturnsWhitelistedNavigationOptions() throws Exception {
		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE + "/routes"))
						.header("Authorization", "Bearer " + adminToken())
						.GET()
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(200);
		JsonNode body = json.readTree(resp.body()).path("data");
		assertThat(body.isArray()).isTrue();
		assertThat(body).extracting(n -> n.path("route").asText())
				.contains("/study/select", "/missions", "/shop", "/stats", "/settings");
	}

	@Test
	void createSystemNotificationFansOutAndRecordsRecipientCount() throws Exception {
		String dedupe = "test-broadcast-" + System.currentTimeMillis();
		Map<String, Object> req = Map.of(
				"title", "Thông báo bảo trì kiểm thử",
				"content", "Hệ thống nâng cấp trong 30 phút.",
				"route", "/settings",
				"dedupeKey", dedupe
		);

		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE))
						.header("Authorization", "Bearer " + adminToken())
						.header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(req)))
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(201);
		JsonNode data = json.readTree(resp.body()).path("data");
		long notifId = data.path("notificationId").asLong();
		createdNotificationIds.add(notifId);
		assertThat(data.path("recipientCount").asInt()).isGreaterThanOrEqualTo(2);

		// Verify notification entity persisted recipient_count
		Notification saved = notificationRepository.findById(notifId).orElseThrow();
		assertThat(saved.getRecipientCount()).isEqualTo(data.path("recipientCount").asInt());
		assertThat(saved.isRevoked()).isFalse();

		// Verify duplicate dedupeKey is rejected with 409
		HttpResponse<String> dupResp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE))
						.header("Authorization", "Bearer " + adminToken())
						.header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(req)))
						.build(),
				HttpResponse.BodyHandlers.ofString());
		assertThat(dupResp.statusCode()).isEqualTo(409);
	}

	@Test
	void listAdminReturnsPaginatedItemsAndSummary() throws Exception {
		// Create a test notification
		Notification n = notificationRepository.save(Notification.builder()
				.title("Tin thử nghiệm danh sách")
				.content("Nội dung thử nghiệm cho admin list.")
				.type(NotificationType.SYSTEM)
				.dedupeKey("list-test-" + System.currentTimeMillis())
				.recipientCount(2)
				.build());
		createdNotificationIds.add(n.getId());

		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE + "?page=0&size=10"))
						.header("Authorization", "Bearer " + adminToken())
						.GET()
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(200);
		JsonNode data = json.readTree(resp.body()).path("data");
		assertThat(data.path("items").isArray()).isTrue();
		assertThat(data.path("totalElements").asLong()).isGreaterThanOrEqualTo(1);
		assertThat(data.path("summary").isMissingNode()).isFalse();
		assertThat(data.path("summary").path("totalSent").asLong()).isGreaterThanOrEqualTo(1);
	}

	@Test
	void summaryCountsEveryAdminMessageAndNoReminder() throws Exception {
		JsonNode before = adminList("?page=0&size=1&type=SYSTEM").path("summary");
		long stamp = System.currentTimeMillis();
		Notification active = notificationRepository.save(Notification.builder().type(NotificationType.SYSTEM)
				.title("Tin đang chạy").content("x").dedupeKey("sum-active-" + stamp).recipientCount(2).build());
		Notification revoked = notificationRepository.save(Notification.builder().type(NotificationType.SYSTEM)
				.title("Tin đã thu hồi").content("x").dedupeKey("sum-revoked-" + stamp).recipientCount(2).build());
		revoked.revoke("admin@test.com", "nhầm", Instant.now());
		notificationRepository.save(revoked);
		Notification reminder = notificationRepository.save(Notification.builder().type(NotificationType.SRS_REMINDER)
				.title("Nhắc ôn").content("x").dedupeKey("sum-srs-" + stamp).build());
		createdNotificationIds.addAll(List.of(active.getId(), revoked.getId(), reminder.getId()));
		User reader = userRepository.findById(createdUserIds.get(0)).orElseThrow();
		userNotificationRepository.save(UserNotification.builder().user(reader).notification(active).isRead(true).build());
		userNotificationRepository.save(UserNotification.builder().user(reader).notification(reminder).isRead(true).build());

		// size=1: the summary must not depend on which rows the page holds
		JsonNode data = adminList("?page=0&size=1&type=SYSTEM");
		JsonNode after = data.path("summary");
		assertThat(after.path("totalSent").asLong() - before.path("totalSent").asLong()).isEqualTo(2);
		assertThat(after.path("activeCount").asLong() - before.path("activeCount").asLong()).isEqualTo(1);
		assertThat(after.path("revokedCount").asLong() - before.path("revokedCount").asLong()).isEqualTo(1);
		assertThat(after.path("totalRecipients").asLong() - before.path("totalRecipients").asLong()).isEqualTo(2);
		assertThat(after.path("totalRead").asLong() - before.path("totalRead").asLong()).isEqualTo(1);
		assertThat(data.path("items")).extracting(n -> n.path("type").asText()).containsOnly("SYSTEM");
	}

	private JsonNode adminList(String query) throws Exception {
		HttpResponse<String> resp = http.send(HttpRequest.newBuilder()
				.uri(URI.create("http://localhost:" + port + BASE + query))
				.header("Authorization", "Bearer " + adminToken()).GET().build(), HttpResponse.BodyHandlers.ofString());
		assertThat(resp.statusCode()).isEqualTo(200);
		return json.readTree(resp.body()).path("data");
	}

	@Test
	void revokeNotificationPurgesUserInboxesAndUpdatesAudit() throws Exception {
		// 1. Create a notification and fan out
		Notification n = notificationRepository.save(Notification.builder()
				.title("Tin cần thu hồi khẩn cấp")
				.content("Thông tin sai cần thu hồi.")
				.type(NotificationType.SYSTEM)
				.dedupeKey("revoke-test-" + System.currentTimeMillis())
				.recipientCount(createdUserIds.size())
				.build());
		createdNotificationIds.add(n.getId());

		// Manually insert inbox rows for learner1 and learner2
		User u1 = userRepository.findById(createdUserIds.get(0)).orElseThrow();
		User u2 = userRepository.findById(createdUserIds.get(1)).orElseThrow();
		userNotificationRepository.save(UserNotification.builder().user(u1).notification(n).isRead(false).build());
		userNotificationRepository.save(UserNotification.builder().user(u2).notification(n).isRead(true).build());

		assertThat(userNotificationRepository.countByNotificationId(n.getId())).isEqualTo(2);

		// 2. Admin calls revoke
		Map<String, String> revokeReq = Map.of("reason", "Phát hiện thông tin ngày giờ sai lệch.");
		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE + "/" + n.getId() + "/revoke"))
						.header("Authorization", "Bearer " + adminToken())
						.header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(revokeReq)))
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(200);
		JsonNode data = json.readTree(resp.body()).path("data");
		assertThat(data.path("status").asText()).isEqualTo("REVOKED");
		assertThat(data.path("removedInboxCount").asInt()).isEqualTo(2);

		// 3. Verify inboxes are completely purged for learners
		assertThat(userNotificationRepository.countByNotificationId(n.getId())).isEqualTo(0);

		// 4. Verify notification is marked revoked in DB
		Notification revoked = notificationRepository.findById(n.getId()).orElseThrow();
		assertThat(revoked.isRevoked()).isTrue();
		assertThat(revoked.getRevokedAt()).isNotNull();
		assertThat(revoked.getRecallReason()).isEqualTo("Phát hiện thông tin ngày giờ sai lệch.");

		// 5. Trying to revoke again returns 400
		HttpResponse<String> secondResp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE + "/" + n.getId() + "/revoke"))
						.header("Authorization", "Bearer " + adminToken())
						.header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(revokeReq)))
						.build(),
				HttpResponse.BodyHandlers.ofString());
		assertThat(secondResp.statusCode()).isEqualTo(400);
	}

	@Test
	void nonAdminUserIsBlockedFromAdminEndpoints() throws Exception {
		User u1 = userRepository.findById(createdUserIds.get(0)).orElseThrow();
		String learnerToken = learnerToken(u1.getId(), u1.getEmail());

		HttpResponse<String> resp = http.send(
				HttpRequest.newBuilder()
						.uri(URI.create("http://localhost:" + port + BASE))
						.header("Authorization", "Bearer " + learnerToken)
						.GET()
						.build(),
				HttpResponse.BodyHandlers.ofString());

		assertThat(resp.statusCode()).isEqualTo(403);
	}

	private String adminToken() {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("self")
				.issuedAt(now)
				.expiresAt(now.plusSeconds(3600))
				.subject("admin@snapvocab.com")
				.claim(SecurityUtils.AUTHORITIES_CLAIM, "ROLE_ADMIN ROLE_USER")
				.claim(SecurityUtils.USER_ID_CLAIM, 1L)
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build(), claims))
				.getTokenValue();
	}

	private String learnerToken(Long userId, String email) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("self")
				.issuedAt(now)
				.expiresAt(now.plusSeconds(3600))
				.subject(email)
				.claim(SecurityUtils.AUTHORITIES_CLAIM, "ROLE_USER")
				.claim(SecurityUtils.USER_ID_CLAIM, userId)
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build(), claims))
				.getTokenValue();
	}
}
