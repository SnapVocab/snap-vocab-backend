package vn.ptit.snapvocab.story.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.ptit.snapvocab.story.config.StoryProperties;
import vn.ptit.snapvocab.story.domain.AiStory;
import vn.ptit.snapvocab.story.domain.dto.GenerateStoryRequest;
import vn.ptit.snapvocab.story.domain.dto.StoryDTO;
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

	@Test
	void savesVietnameseTextAndKeepsSelectedEnglishPhrasesAsClozeAnswers() {
		String sentence = "Lan chần chừ ([[hesitate]]) rồi thì thầm ([[whisper]]) một câu đùa để xua tan sự ngượng ngùng ([[break the ice]]).";
		stubModelSentence(sentence);
		when(stories.save(any(AiStory.class))).thenAnswer(invocation -> invocation.getArgument(0));

		StoryDTO story = service.generateStory(7L, storyRequest());

		assertThat(story.getSentences()).singleElement().satisfies(result -> {
			assertThat(result.getText()).isEqualTo(sentence);
			assertThat(result.getBlanks()).extracting(StoryDTO.StoryBlankDTO::getAnswer)
					.containsExactly("hesitate", "whisper", "break the ice");
		});
	}

	@Test
	void restoresParenthesesAroundModelAnnotationsWithoutLosingClozeAnswers() {
		stubModelSentence("Lan chần chừ [[hesitate]] rồi thì thầm ( [[whisper]] ) một câu đùa để xua tan sự ngượng ngùng [[break the ice]].");
		when(stories.save(any(AiStory.class))).thenAnswer(invocation -> invocation.getArgument(0));

		StoryDTO story = service.generateStory(7L, storyRequest());

		assertThat(story.getSentences()).singleElement().satisfies(result -> {
			assertThat(result.getText()).isEqualTo("Lan chần chừ ([[hesitate]]) rồi thì thầm ([[whisper]]) một câu đùa để xua tan sự ngượng ngùng ([[break the ice]]).");
			assertThat(result.getBlanks()).extracting(StoryDTO.StoryBlankDTO::getAnswer)
					.containsExactly("hesitate", "whisper", "break the ice");
		});
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Lan chần chừ ([[hesitate]]) rồi thì thầm ([[whisper]]).|omitted target words",
			"Lan chần chừ ([[hesitate]]) rồi thì thầm ([[whisper]]) để xua tan sự ngượng ngùng ([[break the ice]]), sau đó quay lại ([[return]]).|annotated an unselected word"
	})
	void rejectsStoriesWithInvalidAnnotations(String sentence, String error) {
		stubModelSentence(sentence);

		assertThatThrownBy(() -> service.generateStory(7L, storyRequest()))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining(error);
		verify(stories, never()).save(any(AiStory.class));
	}

	private GenerateStoryRequest storyRequest() {
		return GenerateStoryRequest.builder().words(List.of("hesitate", "whisper", "break the ice")).build();
	}

	private void stubModelSentence(String sentence) {
		when(users.findById(7L)).thenReturn(Optional.of(new User()));
		when(gateway.generateAndParse(any(), any(), any())).thenAnswer(invocation -> {
			Function<String, Object> parse = invocation.getArgument(2);
			Object parsed = parse.apply("{\"sentences\":[{\"text\":\"" + sentence + "\"}]}");
			return new LlmGatewayService.ValidatedGeneration<>(parsed, "test", "test-model", 0L);
		});
	}
}
