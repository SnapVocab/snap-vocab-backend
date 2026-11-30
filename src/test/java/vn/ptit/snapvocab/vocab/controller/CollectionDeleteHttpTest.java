package vn.ptit.snapvocab.vocab.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
 * WI-NF-01: DELETE /api/collections/{id}. Before the fix (repro 2026-11-20) a SYSTEM collection delete returned 204
 * and removed every learner's SRS cards, daily slots, daily progress and study settings, leaving quiz rows orphaned.
 * HTTP -> Spring Security -> CollectionController -> CollectionService -> LOCAL MySQL; every case checks the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
class CollectionDeleteHttpTest {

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
	@Autowired
	private TopicItemRepository topicItemRepository;
	@Autowired
	private SchemaRepository schemaRepository;
	@Autowired
	private SchemaAttributeGroupRepository groupRepository;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private PlatformTransactionManager transactionManager;

	private User admin;

	@BeforeEach
	void setUp() {
		dataInitializer.run();
		when(cacheManager.getCache(anyString())).thenAnswer(inv -> new ConcurrentMapCache(inv.getArgument(0)));
		admin = newUser();
	}

	@AfterEach
	void cleanUp() {
		for (String table : List.of("fsrs_records", "study_daily_cards", "study_daily_progress", "collection_study_settings",
				"quiz_questions", "quizzes", "topic_item_attribute_values", "topic_item_attribute_groups", "topic_items",
				"topics", "collections")) {
			jdbcTemplate.update("DELETE FROM " + table);
		}
		jdbcTemplate.update("DELETE FROM admin_audit_logs WHERE actor_email LIKE 'it-col-%'");
		jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'it-col-%'");
	}

	/** A collection with one topic and one item. */
	private record Fixture(long collection, long topic, long item) {
	}

	@Test
	@DisplayName("SYSTEM collection with every kind of study data: 409 with a learner count; nothing is deleted")
	void systemCollectionWithLearningData() throws Exception {
		Fixture f = fixture(CollectionType.SYSTEM, null);
		User a = newUser(), b = newUser(), c = newUser();
		fsrs(a, f);
		fsrs(b, f);
		dailyCard(b, f);
		dailyProgress(b, f);
		studySettings(b, f);
		quiz(c, f.topic(), f.item());
		Map<String, Long> before = snapshot(f);

		ResponseEntity<String> resp = delete(f);

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		JsonNode body = new ObjectMapper().readTree(resp.getBody());
		assertThat(body.path("error").asText()).isEqualTo("COLLECTION_HAS_LEARNING_DATA");
		assertThat(body.path("data").path("learners").asLong()).isEqualTo(3);
		assertThat(resp.getBody()).doesNotContain(a.getEmail(), b.getEmail(), c.getEmail());
		assertThat(snapshot(f)).isEqualTo(before);
		assertThat(before).containsEntry("fsrs_records", 2L).containsEntry("study_daily_cards", 1L).containsEntry("study_daily_progress", 1L)
				.containsEntry("collection_study_settings", 1L).containsEntry("quizzes", 1L).containsEntry("quiz_questions", 1L)
				.containsEntry("collections", 1L).containsEntry("topic_items", 1L);
	}

	@Test
	@DisplayName("Each kind of study data on its own is enough to refuse the delete")
	void eachKindOfLearningDataBlocks() {
		Map<String, java.util.function.BiConsumer<User, Fixture>> kinds = new LinkedHashMap<>();
		kinds.put("fsrs", this::fsrs);
		kinds.put("daily card", this::dailyCard);
		kinds.put("daily progress", this::dailyProgress);
		kinds.put("study settings", this::studySettings);
		kinds.put("quiz", (u, f) -> quiz(u, f.topic(), f.item()));
		kinds.forEach((kind, insert) -> {
			Fixture f = fixture(CollectionType.SYSTEM, null);
			insert.accept(newUser(), f);
			Map<String, Long> before = snapshot(f);
			assertThat(delete(f).getStatusCode()).as(kind).isEqualTo(HttpStatus.CONFLICT);
			assertThat(snapshot(f)).as(kind).isEqualTo(before);
		});
	}

	@Test
	@DisplayName("A quiz on another topic holding a question built from this collection's item blocks, and its learner is counted")
	void quizFromAnotherTopicBlocks() throws Exception {
		Fixture f = fixture(CollectionType.SYSTEM, null);
		Fixture elsewhere = fixture(CollectionType.SYSTEM, null);
		quiz(newUser(), elsewhere.topic(), f.item()); // the quiz belongs to another topic, its question to our item

		ResponseEntity<String> resp = delete(f);

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		// Review 2026-11-20: this learner used to be missed (learners = 0); the delete was refused either way.
		assertThat(new ObjectMapper().readTree(resp.getBody()).path("data").path("learners").asLong()).isEqualTo(1);
		assertThat(snapshot(f)).containsEntry("collections", 1L).containsEntry("topic_items", 1L);
	}

	@Test
	@DisplayName("SYSTEM collection nobody has studied: 204, the collection and its content are deleted")
	void systemCollectionWithoutLearningData() {
		Fixture f = fixture(CollectionType.SYSTEM, null);

		assertThat(delete(f).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		assertThat(snapshot(f)).containsEntry("collections", 0L).containsEntry("topics", 0L).containsEntry("topic_items", 0L);
	}

	@Test
	@DisplayName("Personal collection: unchanged, the owner deletes it and their own study data goes with it")
	void personalCollectionUnchanged() {
		User owner = newUser();
		Fixture f = fixture(CollectionType.USER, owner);
		fsrs(owner, f);
		dailyCard(owner, f);
		studySettings(owner, f);

		ResponseEntity<String> resp = restTemplate.exchange("/api/collections/{id}", HttpMethod.DELETE,
				new HttpEntity<>(bearer(owner, "ROLE_USER")), String.class, f.collection());

		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		assertThat(snapshot(f)).containsEntry("collections", 0L).containsEntry("fsrs_records", 0L)
				.containsEntry("study_daily_cards", 0L).containsEntry("collection_study_settings", 0L);
	}

	@Test
	@DisplayName("Race: while the delete holds its locks, every kind of study insert for the collection waits, even under READ COMMITTED")
	void deleteLocksHoldConcurrentInserts() throws Exception {
		Fixture f = fixture(CollectionType.SYSTEM, null);
		User learner = newUser();
		CountDownLatch locked = new CountDownLatch(1), release = new CountDownLatch(1);
		TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
		readCommitted.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
		Thread deleter = new Thread(() -> readCommitted.executeWithoutResult(s -> {
			collectionRepository.lockForDelete(f.collection());
			collectionRepository.lockItemsForDelete(f.collection());
			locked.countDown();
			await(release);
		}));
		deleter.start();
		assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
		try {
			assertThatThrownBy(() -> withLockWait(1, () -> fsrs(learner, f))).hasMessageContaining("Lock wait timeout");
			assertThatThrownBy(() -> withLockWait(1, () -> dailyCard(learner, f))).hasMessageContaining("Lock wait timeout");
			assertThatThrownBy(() -> withLockWait(1, () -> dailyProgress(learner, f))).hasMessageContaining("Lock wait timeout");
			assertThatThrownBy(() -> withLockWait(1, () -> studySettings(learner, f))).hasMessageContaining("Lock wait timeout");
		} finally {
			release.countDown();
			deleter.join(10_000);
		}
		fsrs(learner, f); // once the delete's transaction ends, the insert goes through
		assertThat(snapshot(f)).containsEntry("fsrs_records", 1L);
	}

	/**
	 * Race with StudyService.review (READ COMMITTED), whose first review of the day inserts daily progress (FK lock on
	 * the collection) and then the FSRS card (FK lock on the item); later reviews take the two in the other order.
	 * Before the fix the delete's child-row FOR UPDATE reads waited on the learner's progress row while holding the
	 * item, and the learner's FSRS insert then deadlocked against it.
	 */
	@Test
	@DisplayName("Race: a learner studying while the delete runs neither deadlocks nor loses data, in either lock order")
	void learnerStudyingDuringTheDeleteNeitherDeadlocksNorLosesData() throws Exception {
		assertLearnerAndDeleteBothSafe(this::dailyProgress, this::fsrs);
		assertLearnerAndDeleteBothSafe(this::fsrs, this::dailyCard);
	}

	private void assertLearnerAndDeleteBothSafe(java.util.function.BiConsumer<User, Fixture> first,
			java.util.function.BiConsumer<User, Fixture> then) throws Exception {
		Fixture f = fixture(CollectionType.SYSTEM, null);
		User learner = newUser();
		CountDownLatch firstDone = new CountDownLatch(1), proceed = new CountDownLatch(1);
		java.util.concurrent.atomic.AtomicReference<Throwable> learnerError = new java.util.concurrent.atomic.AtomicReference<>();
		TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
		readCommitted.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
		Thread learnerTx = new Thread(() -> {
			try {
				readCommitted.executeWithoutResult(s -> {
					jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 5");
					try {
						first.accept(learner, f);
						firstDone.countDown();
						await(proceed);
						then.accept(learner, f);
					} finally {
						jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 50");
					}
				});
			} catch (Throwable t) {
				learnerError.set(t);
			}
		});
		learnerTx.start();
		assertThat(firstDone.await(10, TimeUnit.SECONDS)).isTrue();

		java.util.concurrent.CompletableFuture<ResponseEntity<String>> delete = java.util.concurrent.CompletableFuture
				.supplyAsync(() -> delete(f));
		waitUntilDoneOrLockWait(delete); // the delete reached the point where it waits for the learner, or finished
		proceed.countDown();
		learnerTx.join(20_000);
		ResponseEntity<String> resp = delete.get(30, TimeUnit.SECONDS);

		assertThat(learnerError.get()).as("the learner's study transaction").isNull();
		assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(new ObjectMapper().readTree(resp.getBody()).path("error").asText()).isEqualTo("COLLECTION_BUSY");
		assertThat(snapshot(f)).containsEntry("collections", 1L).containsEntry("topic_items", 1L)
				.containsEntry("fsrs_records", 1L);
	}

	private void waitUntilDoneOrLockWait(java.util.concurrent.Future<?> delete) throws InterruptedException {
		vn.ptit.snapvocab.support.LockWaits.await(jdbcTemplate, 5, delete::isDone);
	}

	// ---- helpers ----

	private void withLockWait(int seconds, Runnable insert) {
		new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
			jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = " + seconds);
			try {
				insert.run();
			} finally {
				jdbcTemplate.execute("SET SESSION innodb_lock_wait_timeout = 50");
			}
		});
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(30, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private ResponseEntity<String> delete(Fixture f) {
		return restTemplate.exchange("/api/collections/{id}", HttpMethod.DELETE, new HttpEntity<>(bearer(admin, "ROLE_ADMIN")),
				String.class, f.collection());
	}

	private Fixture fixture(CollectionType type, User owner) {
		Collection collection = collectionRepository.save(Collection.builder().name("IT col " + UUID.randomUUID()).type(type).owner(owner).build());
		Topic topic = topicRepository.save(Topic.builder().collection(collection).name("IT topic")
				.schema(schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow()).build());
		TopicItem item = TopicItem.builder().topic(topic).build();
		SchemaAttributeGroup main = groupRepository.findBySchemaIdWithAttributes(topic.getSchema().getId()).stream()
				.filter(g -> g.getName().equals("main")).findFirst().orElseThrow();
		item.getGroupInstances().add(TopicItemAttributeGroup.builder().item(item).groupDefinition(main).position((short) 1).build());
		return new Fixture(collection.getId(), topic.getId(), topicItemRepository.save(item).getId());
	}

	private void fsrs(User u, Fixture f) {
		jdbcTemplate.update("INSERT INTO fsrs_records (created_at, updated_at, difficulty, due, lapses, reps, stability, state, topic_item_id, user_id, last_review, step) "
				+ "VALUES (NOW(6), NOW(6), 5, NOW(6), 0, 1, 1, 1, ?, ?, NOW(6), 0)", f.item(), u.getId());
	}

	private void dailyCard(User u, Fixture f) {
		jdbcTemplate.update("INSERT INTO study_daily_cards (study_date, collection_id, created_at, topic_item_id, updated_at, user_id) VALUES (CURDATE(), ?, NOW(6), ?, NOW(6), ?)",
				f.collection(), f.item(), u.getId());
	}

	private void dailyProgress(User u, Fixture f) {
		jdbcTemplate.update("INSERT INTO study_daily_progress (study_date, collection_id, created_at, updated_at, user_id) VALUES (CURDATE(), ?, NOW(6), NOW(6), ?)",
				f.collection(), u.getId());
	}

	private void studySettings(User u, Fixture f) {
		jdbcTemplate.update("INSERT INTO collection_study_settings (new_cards_per_day, review_cards_per_day, collection_id, created_at, updated_at, user_id) VALUES (10, 100, ?, NOW(6), NOW(6), ?)",
				f.collection(), u.getId());
	}

	private void quiz(User u, long topicId, long itemId) {
		jdbcTemplate.update("INSERT INTO quizzes (requested_count, created_at, topic_id, updated_at, user_id, create_idempotency_key, topic_name, mode, status) "
				+ "VALUES (5, NOW(6), ?, NOW(6), ?, ?, 'IT', 'MCQ', 'COMPLETED')", topicId, u.getId(), UUID.randomUUID().toString());
		jdbcTemplate.update("INSERT INTO quiz_questions (attempt_count, position, resolved, quiz_id, correct_answer, prompt, outcome, topic_item_id) "
				+ "VALUES (1, 1, 1, LAST_INSERT_ID(), 'a', 'p', 'CORRECT', ?)", itemId);
	}

	private Map<String, Long> snapshot(Fixture f) {
		Map<String, Long> m = new LinkedHashMap<>();
		m.put("collections", count("SELECT COUNT(*) FROM collections WHERE id = ?", f.collection()));
		m.put("topics", count("SELECT COUNT(*) FROM topics WHERE id = ?", f.topic()));
		m.put("topic_items", count("SELECT COUNT(*) FROM topic_items WHERE id = ?", f.item()));
		m.put("topic_item_attribute_groups", count("SELECT COUNT(*) FROM topic_item_attribute_groups WHERE topic_item_id = ?", f.item()));
		m.put("fsrs_records", count("SELECT COUNT(*) FROM fsrs_records WHERE topic_item_id = ?", f.item()));
		m.put("study_daily_cards", count("SELECT COUNT(*) FROM study_daily_cards WHERE collection_id = ?", f.collection()));
		m.put("study_daily_progress", count("SELECT COUNT(*) FROM study_daily_progress WHERE collection_id = ?", f.collection()));
		m.put("collection_study_settings", count("SELECT COUNT(*) FROM collection_study_settings WHERE collection_id = ?", f.collection()));
		m.put("quizzes", count("SELECT COUNT(*) FROM quizzes WHERE topic_id = ?", f.topic()));
		m.put("quiz_questions", count("SELECT COUNT(*) FROM quiz_questions WHERE topic_item_id = ?", f.item()));
		return m;
	}

	private long count(String sql, Object arg) {
		return jdbcTemplate.queryForObject(sql, Long.class, arg);
	}

	private User newUser() {
		return userRepository.save(User.builder().email("it-col-" + UUID.randomUUID() + "@test.local")
				.password("a".repeat(60)).firstName("IT").activated(true).build());
	}

	private HttpHeaders bearer(User user, String authority) {
		JwtClaimsSet claims = JwtClaimsSet.builder().issuedAt(Instant.now()).expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
				.subject(user.getEmail()).claim(SecurityUtils.AUTHORITIES_CLAIM, authority).claim(SecurityUtils.USER_ID_CLAIM, user.getId())
				.build();
		HttpHeaders headers = new HttpHeaders();
		headers.setBearerAuth(jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build(), claims)).getTokenValue());
		return headers;
	}
}
