package vn.ptit.snapvocab.story.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.ptit.snapvocab.story.config.StoryProperties;
import vn.ptit.snapvocab.story.domain.dto.GenerateStoryRequest;
import vn.ptit.snapvocab.story.repository.AiStoryRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateFieldRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

@ExtendWith(MockitoExtension.class)
class StoryServiceTest {

	@Mock private AiStoryRepository stories;
	@Mock private TopicItemAttributeValueRepository values;
	@Mock private TopicItemRepository items;
	@Mock private TemplateFieldRepository fields;
	@Mock private TopicRepository topics;
	@Mock private UserRepository users;
	@Mock private LlmGatewayService gateway;

	private StoryService service;

	@BeforeEach
	void setUp() {
		service = new StoryService(stories, values, items, fields, topics, users, gateway,
				new StoryProperties(), new ObjectMapper());
	}

	@Test
	void exhaustedQuotaStopsBeforeCallingTheModel() {
		when(users.findById(7L)).thenReturn(Optional.of(new User()));
		when(stories.countByUserIdAndCreatedAtBetween(eq(7L), any(), any())).thenReturn(10L);

		assertThatThrownBy(() -> service.generateStory(7L, new GenerateStoryRequest()))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("10/day");
		verifyNoInteractions(gateway);
	}

	@Test
	void aStoryOwnedByAnotherLearnerIsNotReturned() {
		when(stories.findByIdAndUserId(12L, 7L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.getStory(7L, 12L))
				.isInstanceOf(IllegalArgumentException.class).hasMessage("Story not found");
	}
}
