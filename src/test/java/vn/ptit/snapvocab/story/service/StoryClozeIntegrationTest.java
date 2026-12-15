package vn.ptit.snapvocab.story.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.ptit.snapvocab.story.config.StoryProperties;
import vn.ptit.snapvocab.story.domain.AiStory;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeRequest;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeRequest.BlankAnswer;
import vn.ptit.snapvocab.story.repository.AiStoryRepository;
import vn.ptit.snapvocab.support.LocalMySqlJpaTest;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;

@LocalMySqlJpaTest
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=update")
@Import({StoryService.class, StoryProperties.class})
class StoryClozeIntegrationTest {

	@Autowired private StoryService service;
	@Autowired private AiStoryRepository stories;
	@Autowired private UserRepository users;
	@MockitoBean private LlmGatewayService gateway;

	private Long storyId;
	private Long userId;

	@AfterEach
	void removeFixtures() {
		if (storyId != null) stories.deleteById(storyId);
		if (userId != null) users.deleteById(userId);
	}

	@Test
	void improvingTheScoreOnlyAwardsTheAdditionalXpAndRepeatingItAwardsNothing() {
		User learner = users.save(User.builder().email("story-it-" + UUID.randomUUID() + "@example.test")
				.password(new BCryptPasswordEncoder(4).encode("test-password"))
				.firstName("Story").lastName("Tester").exp(0L).activated(true).build());
		userId = learner.getId();
		storyId = stories.save(AiStory.builder().user(learner).title("At the market")
				.targetWordsJson("[\"apple\",\"bread\"]")
				.sentencesJson("""
						[{"blanks":[{"blankIndex":0,"answer":"apple"},{"blankIndex":1,"answer":"bread"}]}]
						""").totalBlanks(2).build()).getId();

		var first = service.submitCloze(userId, storyId,
				new SubmitStoryClozeRequest(List.of(new BlankAnswer(0, " APPLE "))));
		assertThat(first.getCorrectCount()).isEqualTo(1);
		assertThat(first.getXpAwardedNow()).isEqualTo(20);

		var improved = new SubmitStoryClozeRequest(List.of(new BlankAnswer(0, "apple"), new BlankAnswer(1, "bread")));
		assertThat(service.submitCloze(userId, storyId, improved).getXpAwardedNow()).isEqualTo(10);
		assertThat(service.submitCloze(userId, storyId, improved).getXpAwardedNow()).isZero();
		assertThat(stories.findById(storyId).orElseThrow().getBestScore()).isEqualTo(100);
		assertThat(users.findById(userId).orElseThrow().getExp()).isEqualTo(30L);
	}
}
