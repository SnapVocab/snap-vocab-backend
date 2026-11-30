package vn.ptit.snapvocab.quiz.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import io.minio.MinioClient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.ptit.snapvocab.config.DataInitializer;
import vn.ptit.snapvocab.quiz.domain.Quiz;
import vn.ptit.snapvocab.quiz.domain.dto.CreateQuizRequest;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizDirection;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizMode;
import vn.ptit.snapvocab.quiz.service.QuizContentResolver;
import vn.ptit.snapvocab.quiz.service.QuizGenerator;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.support.LocalDatabaseGuard;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.TopicItem;
import vn.ptit.snapvocab.vocab.domain.TopicItemAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.TopicItemAttributeValue;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaAttributeGroupRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * WI-QZ-01: quiz_questions.topic_item_id has no foreign key, so a quiz created while an admin deletes one of its words
 * could keep a question pointing at a deleted item. Spies hold quiz creation at a fixed point and the admin DELETE runs
 * there, so each interleaving is forced, not timed. HTTP -> QuizController / TopicController -> LOCAL MySQL.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
class QuizCreateDeleteRaceTest {

	private static final String ORPHANS = """
			SELECT COUNT(*) FROM quiz_questions qq LEFT JOIN topic_items ti ON ti.id = qq.topic_item_id
			WHERE qq.topic_item_id IS NOT NULL AND ti.id IS NULL""";

	@MockitoBean
	private MinioClient minioClient;
	@MockitoBean
	private RedissonClient redissonClient;
	@MockitoBean
	private CacheManager cacheManager;
	@MockitoSpyBean
	private QuizContentResolver contentResolver;
	@MockitoSpyBean
	private QuizGenerator generator;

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
	private TemplateRepository templateRepository;
	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User learner;
	private User admin;

	@BeforeEach
	void setUp() {
		dataInitializer.run();
		when(cacheManager.getCache(anyString())).thenAnswer(inv -> new ConcurrentMapCache(inv.getArgument(0)));
		learner = newUser();
		admin = newUser();
	}

	@AfterEach
	void cleanUp() {
		Mockito.reset(contentResolver, generator);
		for (String table : List.of("quiz_matching_attempts", "quiz_question_options", "quiz_matching_tiles", "quiz_questions",
				"quizzes", "topic_item_attribute_values", "topic_item_attribute_groups", "topic_items", "topics", "collections")) {
			jdbcTemplate.update("DELETE FROM " + table);
		}
		jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'it-qz-%'");
	}

	@Test
	@DisplayName("Word deleted after the quiz read its words but before it locked them: the quiz never references it")
	void deletedBeforeTheQuizLocksItsWords() {
		Topic topic = seedTopic(5);
		AtomicReference<ResponseEntity<String>> deleteResp = new AtomicReference<>();
		doAnswer(inv -> {
			@SuppressWarnings("unchecked")
			List<QuizContentResolver.ItemContent> items = (List<QuizContentResolver.ItemContent>) inv.callRealMethod();
			deleteResp.set(deleteItem(topic, items.get(0).topicItemId()));
			return items;
		}).when(contentResolver).resolve(any(), any());

		ResponseEntity<String> create = createQuiz(topic);

		assertThat(deleteResp.get().getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT); // nobody had the word yet
		assertThat(create.getStatusCode().value()).as(create.getBody()).isIn(201, 422);
		assertThat(count(ORPHANS)).as("quiz questions pointing at a deleted word").isZero();
	}

	@Test
	@DisplayName("Admin deletes a word while the quiz is being built from it: the delete waits, then sees the quiz and refuses")
	void deletedWhileTheQuizIsBeingBuilt() throws Exception {
		Topic topic = seedTopic(5);
		long itemId = topicItemRepository.findAll().stream().filter(i -> i.getTopic().getId().equals(topic.getId()))
				.findFirst().orElseThrow().getId();
		AtomicReference<CompletableFuture<ResponseEntity<String>>> delete = new AtomicReference<>();
		java.util.concurrent.atomic.AtomicBoolean waited = new java.util.concurrent.atomic.AtomicBoolean();
		doAnswer(inv -> {
			delete.set(CompletableFuture.supplyAsync(() -> deleteItem(topic, itemId)));
			waited.set(vn.ptit.snapvocab.support.LockWaits.await(jdbcTemplate, 5, delete.get()::isDone));
			return inv.callRealMethod();
		}).when(generator).populateMcq(any(Quiz.class), any(), any(), anyInt());

		ResponseEntity<String> create = createQuiz(topic);
		ResponseEntity<String> deleteResp = delete.get().get(30, TimeUnit.SECONDS);

		assertThat(waited).as("the admin delete waited for the quiz's lock on the word").isTrue();
		assertThat(create.getStatusCode()).as(create.getBody()).isEqualTo(HttpStatus.CREATED);
		assertThat(count(ORPHANS)).as("quiz questions pointing at a deleted word; delete answered %s %s",
				deleteResp.getStatusCode(), deleteResp.getBody()).isZero();
		assertThat(deleteResp.getStatusCode()).as(deleteResp.getBody()).isEqualTo(HttpStatus.CONFLICT);
		assertThat(topicItemRepository.existsById(itemId)).isTrue();
	}

	// ---- helpers ----

	private void waitUntilDoneOrLockWait(Future<?> f) throws InterruptedException {
		vn.ptit.snapvocab.support.LockWaits.await(jdbcTemplate, 5, f::isDone);
	}

	private ResponseEntity<String> createQuiz(Topic topic) {
		HttpHeaders headers = bearer(learner, "ROLE_USER");
		headers.setContentType(MediaType.APPLICATION_JSON);
		headers.set("Idempotency-Key", UUID.randomUUID().toString());
		return restTemplate.postForEntity("/api/me/quizzes",
				new HttpEntity<>(new CreateQuizRequest(topic.getId(), QuizMode.MCQ, QuizDirection.EN_VI, 5), headers), String.class);
	}

	private ResponseEntity<String> deleteItem(Topic topic, long itemId) {
		return restTemplate.exchange("/api/topics/{topicId}/items/{itemId}", HttpMethod.DELETE,
				new HttpEntity<>(bearer(admin, "ROLE_ADMIN")), String.class, topic.getId(), itemId);
	}

	private long count(String sql, Object... args) {
		return jdbcTemplate.queryForObject(sql, Long.class, args);
	}

	private Topic seedTopic(int words) {
		Schema schema = schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow();
		Collection collection = collectionRepository.save(Collection.builder().name("IT quiz race " + UUID.randomUUID())
				.type(CollectionType.SYSTEM).build());
		Topic topic = topicRepository.save(Topic.builder().collection(collection).name("IT quiz race").schema(schema)
				.activeTemplate(templateRepository.findBySchemaIdAndCode(schema.getId(), "STANDARD").orElseThrow()).build());
		Map<String, SchemaAttribute> attrs = groupRepository.findBySchemaIdWithAttributes(schema.getId()).stream()
				.flatMap(g -> g.getAttributes().stream())
				.collect(Collectors.toMap(a -> a.getGroup().getName() + "." + a.getName(), a -> a));
		for (int i = 1; i <= words; i++) {
			TopicItem item = TopicItem.builder().topic(topic).build();
			item.getGroupInstances().add(group(item, attrs, "main", Map.of("word", "word" + i, "translation", "nghĩa " + i,
					"definition_translation", "định nghĩa " + i)));
			item.getGroupInstances().add(group(item, attrs, "meaning", Map.of("meaning", "definition of word" + i)));
			topicItemRepository.save(item);
		}
		return topic;
	}

	private static TopicItemAttributeGroup group(TopicItem item, Map<String, SchemaAttribute> attrs, String name,
			Map<String, String> values) {
		SchemaAttributeGroup definition = attrs.get(name + "." + values.keySet().iterator().next()).getGroup();
		TopicItemAttributeGroup group = TopicItemAttributeGroup.builder().item(item).groupDefinition(definition)
				.position((short) 1).build();
		values.forEach((attr, value) -> group.getValues().add(TopicItemAttributeValue.builder().groupInstance(group)
				.attribute(attrs.get(name + "." + attr)).value(value).build()));
		return group;
	}

	private User newUser() {
		return userRepository.save(User.builder().email("it-qz-" + UUID.randomUUID() + "@test.local")
				.password("a".repeat(60)).firstName("IT").activated(true).build());
	}

	private HttpHeaders bearer(User user, String authority) {
		JwtClaimsSet claims = JwtClaimsSet.builder().issuedAt(Instant.now()).expiresAt(Instant.now().plus(1, ChronoUnit.HOURS))
				.subject(user.getEmail()).claim(SecurityUtils.AUTHORITIES_CLAIM, authority)
				.claim(SecurityUtils.USER_ID_CLAIM, user.getId()).build();
		HttpHeaders headers = new HttpHeaders();
		headers.setBearerAuth(jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(SecurityUtils.JWT_ALGORITHM).build(), claims))
				.getTokenValue());
		return headers;
	}
}
