package vn.ptit.snapvocab.vocab.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.vocab.service.TopicService;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.ptit.snapvocab.config.DataInitializer;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.support.LocalDatabaseGuard;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.TopicItem;
import vn.ptit.snapvocab.vocab.domain.TopicItemAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaAttributeGroupRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * WI-04: DELETE /api/topics/{topicId}/items/{itemId} once someone has learning data on the item. Every case
 * checks the database after the call, not only the status code.
 * HTTP -> Spring Security (Bearer JWT) -> TopicController -> TopicService -> LOCAL MySQL (snapvocab_it).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
class TopicItemDeleteHttpTest {

	@MockitoBean
	private MinioClient minioClient;

	@MockitoBean
	private RedissonClient redissonClient;

	@MockitoBean
	private CacheManager cacheManager;

	@Autowired
	private TestRestTemplate restTemplate;

	@Autowired
	private DataInitializer dataInitializer;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private CollectionRepository collectionRepository;

	@Autowired
	private TopicRepository topicRepository;

	// Observe and coordinate the real repository calls in the concurrent delete tests.
	@org.springframework.test.context.bean.override.mockito.MockitoSpyBean
	private TopicItemRepository topicItemRepository;

	@Autowired
	private SchemaRepository schemaRepository;

	@Autowired
	private SchemaAttributeGroupRepository groupRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private TopicService topicService;

	private User admin;
	private User learner;

	@BeforeEach
	void setUp() {
		dataInitializer.run();
		// deleteTopicItem is @CacheEvict("topic-items"); the mocked manager needs a real cache to evict from.
		when(cacheManager.getCache(anyString())).thenAnswer(inv -> new ConcurrentMapCache(inv.getArgument(0)));
		admin = newUser("it-del-admin-");
		learner = newUser("it-del-learner-");
	}

	@AfterEach
	void cleanUp() {
		for (String table : List.of("fsrs_records", "study_daily_cards", "quiz_questions", "quizzes", "topic_item_attribute_values",
				"topic_item_attribute_groups", "topic_items", "topics", "collections")) {
			jdbcTemplate.update("DELETE FROM " + table);
		}
		jdbcTemplate.update("DELETE FROM user_authorities WHERE user_id IN (SELECT id FROM users WHERE email LIKE 'it-del-%')");
		jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'it-del-%'");
	}

	// Before WI-04 (repro 2026-11-20): this DELETE returned 204 and dropped every learner's FSRS record on the item.
	@Test
	@DisplayName("SYSTEM item with study history: 409 with a learner count, and the item and every learner's history stay")
	void systemItemWithLearningData() throws Exception {
		Topic topic = newTopic(CollectionType.SYSTEM, null);
		TopicItem item = newItem(topic);
		User second = newUser("it-del-learner-");
		User third = newUser("it-del-learner-");
		studied(learner, item);
		studied(second, item);
		dailyCard(second, item, topic);
		quizQuestion(third, item, topic);
		long groupsBefore = count("SELECT COUNT(*) FROM topic_item_attribute_groups WHERE topic_item_id = ?", item.getId());
		assertThat(groupsBefore).isEqualTo(1);

		ResponseEntity<String> resp = delete(item, token(admin, "ROLE_ADMIN"));

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		JsonNode body = new ObjectMapper().readTree(resp.getBody());
		assertThat(body.path("error").asText()).isEqualTo("TOPIC_ITEM_HAS_LEARNING_DATA");
		assertThat(body.path("data").path("learners").asLong()).isEqualTo(3);
		assertThat(resp.getBody()).doesNotContain(learner.getEmail(), second.getEmail(), third.getEmail());

		assertThat(topicItemRepository.existsById(item.getId())).isTrue();
		assertThat(fsrsCount(learner)).isEqualTo(1);
		assertThat(fsrsCount(second)).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM study_daily_cards WHERE topic_item_id = ?", item.getId())).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM quiz_questions WHERE topic_item_id = ?", item.getId())).isEqualTo(1);
		assertThat(count("SELECT COUNT(*) FROM topic_item_attribute_groups WHERE topic_item_id = ?", item.getId())).isEqualTo(groupsBefore);
	}

	@Test
	@DisplayName("SYSTEM item only used in a quiz: 409 too, so quiz history keeps its word")
	void systemItemOnlyInQuizHistory() {
		Topic topic = newTopic(CollectionType.SYSTEM, null);
		TopicItem item = newItem(topic);
		quizQuestion(learner, item, topic);

		ResponseEntity<String> resp = delete(item, token(admin, "ROLE_ADMIN"));

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(topicItemRepository.existsById(item.getId())).isTrue();
	}

	@Test
	@DisplayName("SYSTEM item nobody has studied: admin DELETE succeeds")
	void systemItemWithoutLearningData() {
		TopicItem item = newItem(newTopic(CollectionType.SYSTEM, null));

		ResponseEntity<String> resp = delete(item, token(admin, "ROLE_ADMIN"));

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		assertThat(topicItemRepository.existsById(item.getId())).isFalse();
	}

	@Test
	@DisplayName("Learner deletes a word they studied in their own topic: succeeds and drops their own FSRS record (out of WI-04 scope)")
	void personalItemWithOwnLearningData() {
		TopicItem item = newItem(newTopic(CollectionType.USER, learner));
		studied(learner, item);

		ResponseEntity<String> resp = delete(item, token(learner, "ROLE_USER"));

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		assertThat(topicItemRepository.existsById(item.getId())).isFalse();
		assertThat(fsrsCount(learner)).isZero();
	}

	private long fsrsCount(User user) {
		return count("SELECT COUNT(*) FROM fsrs_records WHERE user_id = ?", user.getId());
	}

	private long count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Long.class, args);
	}

	private void dailyCard(User user, TopicItem item, Topic topic) {
		jdbcTemplate.update("""
				INSERT INTO study_daily_cards (study_date, collection_id, created_at, topic_item_id, updated_at, user_id)
				VALUES (CURDATE(), ?, NOW(6), ?, NOW(6), ?)""", topic.getCollection().getId(), item.getId(), user.getId());
	}

	private void quizQuestion(User user, TopicItem item, Topic topic) {
		jdbcTemplate.update("""
				INSERT INTO quizzes (requested_count, created_at, topic_id, updated_at, user_id, create_idempotency_key, topic_name, mode, status)
				VALUES (5, NOW(6), ?, NOW(6), ?, ?, 'IT', 'MCQ', 'COMPLETED')""", topic.getId(), user.getId(), UUID.randomUUID().toString());
		jdbcTemplate.update("""
				INSERT INTO quiz_questions (attempt_count, position, resolved, quiz_id, correct_answer, prompt, outcome, topic_item_id)
				VALUES (1, 1, 1, LAST_INSERT_ID(), 'a', 'p', 'CORRECT', ?)""", item.getId());
	}

	// ---- Race between the delete's check and its deletes (WI-04, PO 2026-11-20). ----

	@Test
	@DisplayName("Race: a learner's FSRS card inserted but not yet committed when the admin delete starts is not lost")
	void studyCommittedDuringTheDeleteIsKept() throws Exception {
		assertConcurrentStudyKept(item -> studied(learner, item), "fsrs_records");
	}

	@Test
	@DisplayName("Race: a learner's daily card inserted but not yet committed when the admin delete starts is not lost")
	void dailyCardCommittedDuringTheDeleteIsKept() throws Exception {
		assertConcurrentStudyKept(item -> dailyCard(learner, item, item.getTopic()), "study_daily_cards");
	}

	/**
	 * Hold the learner's insert open until the DELETE reaches its real item-lock query. Keep the insert open
	 * while checking that the query cannot finish, then commit and inspect the original HTTP response.
	 */
	private void assertConcurrentStudyKept(java.util.function.Consumer<TopicItem> study, String studyTable) throws Exception {
		TopicItem item = newItem(newTopic(CollectionType.SYSTEM, null));
		CountDownLatch inserted = new CountDownLatch(1);
		CountDownLatch commit = new CountDownLatch(1);
		CountDownLatch lockStarted = new CountDownLatch(1);
		CountDownLatch lockFinished = new CountDownLatch(1);
		var forward = mockingDetails(topicItemRepository).getMockCreationSettings().getDefaultAnswer();
		doAnswer(invocation -> {
			lockStarted.countDown();
			try {
				return forward.answer(invocation);
			} finally {
				lockFinished.countDown();
			}
		}).when(topicItemRepository).lockForDelete(item.getId());

		CompletableFuture<Void> learnerTx = CompletableFuture.runAsync(() ->
				new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
					study.accept(item);
					inserted.countDown();
					awaitQuietly(commit);
				}));

		CompletableFuture<ResponseEntity<String>> delete = null;
		try {
			assertThat(inserted.await(10, TimeUnit.SECONDS)).as("the learner inserted a card").isTrue();
			delete = CompletableFuture.supplyAsync(() -> delete(item, token(admin, "ROLE_ADMIN")));
			assertThat(lockStarted.await(10, TimeUnit.SECONDS)).as("the delete reached the item lock").isTrue();
			assertThat(lockFinished.await(1, TimeUnit.SECONDS))
					.as("the item lock is held by the uncommitted learner transaction").isFalse();
		} finally {
			commit.countDown();
			learnerTx.get(10, TimeUnit.SECONDS);
			if (delete != null) {
				delete.get(30, TimeUnit.SECONDS);
			}
		}

		ResponseEntity<String> resp = delete.join();
		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(new ObjectMapper().readTree(resp.getBody()).path("error").asText())
				.isEqualTo("TOPIC_ITEM_HAS_LEARNING_DATA");
		assertThat(topicItemRepository.existsById(item.getId())).isTrue();
		assertThat(count("SELECT COUNT(*) FROM " + studyTable + " WHERE topic_item_id = ? AND user_id = ?",
				item.getId(), learner.getId())).isEqualTo(1);
	}

	@Test
	@DisplayName("Race: a learner who starts studying while the delete holds its locks waits, then fails on the deleted item; nothing orphaned")
	void studyStartedDuringTheDeleteWaitsAndFails() throws Exception {
		TopicItem item = newItem(newTopic(CollectionType.SYSTEM, null));
		CountDownLatch checked = new CountDownLatch(1), finish = new CountDownLatch(1);
		Thread adminTx = new Thread(() -> {
			SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
					admin.getEmail(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
			try {
				new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
					topicService.deleteTopicItem(item.getTopic().getId(), item.getId());
					checked.countDown();
					awaitQuietly(finish);
				});
			} finally {
				SecurityContextHolder.clearContext();
			}
		});
		adminTx.start();
		assertThat(checked.await(10, TimeUnit.SECONDS)).isTrue();
		try {
			assertThatThrownBy(() -> withLockWait(() -> studied(learner, item))).hasMessageContaining("Lock wait timeout");
		} finally {
			finish.countDown();
			adminTx.join(10_000);
		}
		assertThat(topicItemRepository.existsById(item.getId())).isFalse();
		assertThatThrownBy(() -> studied(learner, item)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
		assertThat(fsrsCount(learner)).isZero();
	}

	/**
	 * The delete is held right after its learner check and before its deletes, inside a READ COMMITTED
	 * transaction (no gap locks). A learner's first FSRS card for the item must not be able to commit in that window:
	 * before the parent-row lock it did, and the delete then removed it (repro 2026-11-20 on MySQL 9.1).
	 */
	@Test
	@DisplayName("Race under READ COMMITTED: a card inserted between the delete's check and its deletes cannot be lost")
	void studyInsertedBetweenTheCheckAndTheDeleteIsNotLost() throws Exception {
		TopicItem item = newItem(newTopic(CollectionType.SYSTEM, null));
		CountDownLatch checked = new CountDownLatch(1), finish = new CountDownLatch(1);
		// The repository is a JDK proxy, so Spring's spy forwards to it (its default answer) instead of a real method.
		org.mockito.stubbing.Answer<?> forward = mockingDetails(topicItemRepository)
				.getMockCreationSettings().getDefaultAnswer();
		doAnswer(inv -> {
			Object learners = forward.answer(inv);
			checked.countDown();
			awaitQuietly(finish);
			return learners;
		}).when(topicItemRepository).findItemLearners(item.getId());
		TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
		readCommitted.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
		java.util.concurrent.atomic.AtomicReference<Throwable> adminError = new java.util.concurrent.atomic.AtomicReference<>();
		Thread adminTx = new Thread(() -> {
			SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
					admin.getEmail(), null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
			try {
				readCommitted.executeWithoutResult(s -> topicService.deleteTopicItem(item.getTopic().getId(), item.getId()));
			} catch (Throwable t) {
				adminError.set(t);
			} finally {
				SecurityContextHolder.clearContext();
			}
		});
		adminTx.start();
		assertThat(checked.await(10, TimeUnit.SECONDS)).as("delete reached its last check; admin error: %s", adminError).isTrue();
		Throwable learnerInsert = null;
		try {
			withLockWait(() -> studied(learner, item));
		} catch (Throwable t) {
			learnerInsert = t;
		} finally {
			finish.countDown();
			adminTx.join(10_000);
		}
		org.mockito.Mockito.reset(topicItemRepository);

		long kept = fsrsCount(learner);
		assertThat(kept == 1 || (learnerInsert != null && learnerInsert.getMessage().contains("Lock wait timeout")))
				.as("the learner's card is either kept or was never written (insert held back), never silently deleted;"
						+ " insert error: %s, cards kept: %s", learnerInsert, kept)
				.isTrue();
		assertThat(learnerInsert).as("the card insert must wait for the delete").isNotNull();
	}

	private void withLockWait(Runnable insert) {
		new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
			jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 1");
			try {
				insert.run();
			} finally {
				jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 50");
			}
		});
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private ResponseEntity<String> delete(TopicItem item, String bearer) {
		HttpHeaders headers = new HttpHeaders();
		headers.setBearerAuth(bearer);
		return restTemplate.exchange("/api/topics/{topicId}/items/{itemId}", HttpMethod.DELETE,
				new HttpEntity<>(headers), String.class, item.getTopic().getId(), item.getId());
	}

	private User newUser(String prefix) {
		return userRepository.save(User.builder()
				.email(prefix + UUID.randomUUID() + "@test.local")
				.password("a".repeat(60))
				.firstName("IT")
				.activated(true)
				.build());
	}

	private Topic newTopic(CollectionType type, User owner) {
		Collection collection = collectionRepository.save(Collection.builder()
				.name("IT delete collection").type(type).owner(owner).build());
		return topicRepository.save(Topic.builder()
				.collection(collection)
				.name("IT delete topic")
				.schema(schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow())
				.build());
	}

	private TopicItem newItem(Topic topic) {
		TopicItem item = TopicItem.builder().topic(topic).build();
		SchemaAttributeGroup main = groupRepository.findBySchemaIdWithAttributes(topic.getSchema().getId()).stream()
				.filter(g -> g.getName().equals("main")).findFirst().orElseThrow();
		item.getGroupInstances().add(TopicItemAttributeGroup.builder().item(item).groupDefinition(main).position((short) 1).build());
		return topicItemRepository.save(item);
	}

	private void studied(User user, TopicItem item) {
		jdbcTemplate.update("""
				INSERT INTO fsrs_records (created_at, updated_at, difficulty, due, lapses, reps, stability, state,
				    topic_item_id, user_id, last_review, step)
				VALUES (NOW(6), NOW(6), 5, NOW(6), 0, 1, 1, 1, ?, ?, NOW(6), 0)""", item.getId(), user.getId());
	}

	private String token(User user, String authority) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
				.subject(user.getEmail())
				.claim(SecurityUtils.AUTHORITIES_CLAIM, authority)
				.claim(SecurityUtils.USER_ID_CLAIM, user.getId())
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build(), claims))
				.getTokenValue();
	}
}
