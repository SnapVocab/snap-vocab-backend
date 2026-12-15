package vn.ptit.snapvocab.scan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import vn.ptit.snapvocab.scan.config.ScanProperties;
import vn.ptit.snapvocab.scan.domain.ScanRequest;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanQuotaDTO;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;
import vn.ptit.snapvocab.scan.exception.ScanException;
import vn.ptit.snapvocab.scan.repository.ScanRequestRepository;
import vn.ptit.snapvocab.support.LocalMySqlJpaTest;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;

@LocalMySqlJpaTest
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=update")
class ScanQuotaIntegrationTest {

	@Autowired private ScanRequestRepository requests;
	@Autowired private UserRepository users;
	@Autowired private PlatformTransactionManager transactions;
	@Autowired private JdbcTemplate jdbc;
	@MockitoBean private RedissonClient redisson;
	@MockitoBean private RLock lock;

	private ScanQuotaService quota;
	private User learner;
	private Instant midnight;

	@BeforeEach
	void setUp() throws InterruptedException {
		ScanProperties properties = new ScanProperties();
		Clock clock = Clock.system(ZoneId.of(properties.getZone()));
		midnight = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
		learner = users.save(User.builder().email("scan-it-" + UUID.randomUUID() + "@example.test")
				.password(new BCryptPasswordEncoder(4).encode("test-password"))
				.firstName("Scan").lastName("Tester").activated(true).build());
		quota = new ScanQuotaService(requests, users, redisson, transactions, properties, clock);
		when(redisson.getLock("scan:quota-lock:" + learner.getId())).thenReturn(lock);
		when(lock.tryLock(anyLong(), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(true);
	}

	@AfterEach
	void removeTestData() {
		if (learner != null) {
			jdbc.update("DELETE FROM scan_requests WHERE user_id = ?", learner.getId());
			users.deleteById(learner.getId());
		}
	}

	@Test
	void twentiethScanIsPersistedAndTheNextAttemptIsRecordedWithoutConsumingQuota() {
		for (int i = 0; i < 19; i++) {
			saveScan(ScanStatus.DONE, midnight);
		}
		saveScan(ScanStatus.FAILED, midnight);
		saveScan(ScanStatus.DONE, midnight.minusSeconds(1));
		assertThat(quota.quota(learner.getId()).remaining()).isEqualTo(1);

		String accepted = quota.reserve(learner.getId(), "scans/test/accepted.jpg", ScanStatus.PENDING).getId();
		assertThat(requests.findById(accepted).orElseThrow().getStatus()).isEqualTo(ScanStatus.PENDING);

		assertThatThrownBy(() -> quota.reserve(learner.getId(), "scans/test/refused.jpg", ScanStatus.PENDING))
				.isInstanceOfSatisfying(ScanException.class, error -> {
					assertThat(error.getCode()).isEqualTo(ScanErrorCode.QUOTA_EXCEEDED);
					assertThat(((ScanQuotaDTO) error.getDetails()).remaining()).isZero();
				});
		assertThat(quota.quota(learner.getId()).used()).isEqualTo(20);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM scan_requests WHERE user_id = ?"
				+ " AND status = 'FAILED' AND error_code = 'QUOTA_EXCEEDED'", Integer.class, learner.getId()))
				.isEqualTo(1);
	}

	private void saveScan(ScanStatus status, Instant createdAt) {
		String id = UUID.randomUUID().toString();
		requests.saveAndFlush(ScanRequest.builder().id(id).user(learner).status(status).build());
		jdbc.update("UPDATE scan_requests SET created_at = ? WHERE id = ?", Timestamp.from(createdAt), id);
	}
}
