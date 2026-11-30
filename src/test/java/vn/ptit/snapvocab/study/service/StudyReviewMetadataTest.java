package vn.ptit.snapvocab.study.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.openspacedrepetition.Rating;
import io.minio.MinioClient;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.support.LocalDatabaseGuard;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.TopicItem;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * PD-ANL-07 (PO 2026-11-29): the review's learning event carries the card as it was before the rating, and writing
 * it changes no schedule. Two learners rate the same card the same way, one with the metadata on, one with it off.
 * The ratings keep the card in its learning steps, which FSRS does not fuzz, so both schedules are exact.
 */
@SpringBootTest
@ActiveProfiles("test")
@ContextConfiguration(initializers = LocalDatabaseGuard.class)
@Transactional
class StudyReviewMetadataTest {

	@MockitoBean
	MinioClient minioClient;
	@MockitoBean
	RedissonClient redissonClient;
	@MockitoBean
	CacheManager cacheManager;

	@Autowired
	StudyService studyService;
	@Autowired
	UserRepository userRepository;
	@Autowired
	CollectionRepository collectionRepository;
	@Autowired
	TopicRepository topicRepository;
	@Autowired
	TopicItemRepository topicItemRepository;
	@Autowired
	SchemaRepository schemaRepository;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	EntityManager entityManager;

	private final ObjectMapper json = new ObjectMapper();

	@BeforeEach
	void noCaching() {
		when(cacheManager.getCache(anyString())).thenAnswer(call -> new ConcurrentMapCache(call.getArgument(0)));
	}

	@AfterEach
	void metadataOn() {
		metadata(true);
	}

	/** On the target: StudyService is a transactional proxy. */
	private void metadata(boolean on) {
		Object target = AopTestUtils.getTargetObject(studyService);
		ReflectionTestUtils.setField(target, "reviewMetadata", on);
	}

	@Test
	void theSameRatingsGiveTheSameScheduleWithTheMetadataOnOrOff() throws Exception {
		Collection collection = collectionRepository.save(Collection.builder().name("sys").type(CollectionType.SYSTEM).build());
		Topic topic = topicRepository.save(Topic.builder().collection(collection).name("topic")
				.schema(schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow()).build());
		TopicItem card = topicItemRepository.save(TopicItem.builder().topic(topic).build());

		User on = learner();
		User off = learner();
		List<Map<String, Object>> withMetadata = rate(on, topic, card, true);
		List<Map<String, Object>> without = rate(off, topic, card, false);
		assertThat(withMetadata).hasSize(3).isEqualTo(without);

		List<JsonNode> onEvents = events(on);
		assertThat(onEvents.get(0).get("stateBefore").asText()).isEqualTo("NEW");
		assertThat(onEvents.get(0).has("daysSinceLastReview")).as("first rating has no previous one").isFalse();
		assertThat(onEvents.get(0).has("retrievability")).isFalse();
		assertThat(onEvents.get(1).get("stateBefore").asText()).isEqualTo("LEARNING");
		assertThat(onEvents.get(1).get("daysSinceLastReview").asInt()).isEqualTo(3);
		assertThat(onEvents.get(1).get("retrievability").asDouble()).isStrictlyBetween(0.0, 1.0);
		assertThat(onEvents.get(2).get("daysSinceLastReview").asInt()).isZero();
		for (JsonNode e : events(off)) {
			assertThat(e.has("stateBefore") || e.has("daysSinceLastReview") || e.has("retrievability")).isFalse();
			assertThat(e.get("rating").asText()).isNotBlank();
		}
	}

	/** AGAIN, three days pass, HARD, AGAIN: every step is a learning step. Returns the card after each rating. */
	private List<Map<String, Object>> rate(User user, Topic topic, TopicItem card, boolean metadata) {
		metadata(metadata);
		List<Map<String, Object>> states = new ArrayList<>();
		studyService.submitRating(user.getId(), topic.getId(), card.getId(), Rating.AGAIN);
		states.add(state(user, card));
		jdbc.update("UPDATE fsrs_records SET last_review = last_review - INTERVAL 3 DAY, due = due - INTERVAL 3 DAY"
				+ " WHERE user_id = ? AND topic_item_id = ?", user.getId(), card.getId());
		entityManager.clear();
		studyService.submitRating(user.getId(), topic.getId(), card.getId(), Rating.HARD);
		states.add(state(user, card));
		studyService.submitRating(user.getId(), topic.getId(), card.getId(), Rating.AGAIN);
		states.add(state(user, card));
		return states;
	}

	/** Everything FSRS decides; the next review as a delay from this one, since the two learners rate milliseconds apart. */
	private Map<String, Object> state(User user, TopicItem card) {
		entityManager.flush();
		return jdbc.queryForMap("SELECT state, step, stability, difficulty, reps, lapses,"
				+ " TIMESTAMPDIFF(SECOND, last_review, due) AS dueAfterSeconds"
				+ " FROM fsrs_records WHERE user_id = ? AND topic_item_id = ?", user.getId(), card.getId());
	}

	private List<JsonNode> events(User user) throws Exception {
		List<JsonNode> out = new ArrayList<>();
		for (String m : jdbc.queryForList("SELECT metadata FROM learning_events WHERE user_id = ?"
				+ " AND event_type = 'SRS_REVIEW_COMPLETED' ORDER BY id", String.class, user.getId())) {
			out.add(json.readTree(m));
		}
		return out;
	}

	private User learner() {
		return userRepository.save(User.builder().email("study-meta-" + UUID.randomUUID() + "@snapvocab.local")
				.password("a".repeat(60)).firstName("Learner").activated(true).build());
	}
}
