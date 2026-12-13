package vn.ptit.snapvocab.story.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.ptit.snapvocab.story.config.StoryProperties;
import vn.ptit.snapvocab.story.domain.AiStory;
import vn.ptit.snapvocab.story.domain.dto.GenerateStoryRequest;
import vn.ptit.snapvocab.story.domain.dto.StoryDTO;
import vn.ptit.snapvocab.story.repository.AiStoryRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.repository.TemplateFieldRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

@ExtendWith(MockitoExtension.class)
class StoryServiceTest {
	private static final String VALID_SENTENCES = """
			{"title":"Một câu đùa", "targetWords":[], "sentences":[{"paragraph":1,"text":"Lan chần chừ rồi thì thầm một câu đùa để xua tan sự ngượng ngùng.",
			"annotations":[{"wordId":3,"span":"xua tan sự ngượng ngùng"}, {"wordId":1,"span":"chần chừ"}, {"wordId":2,"span":"thì thầm"}]}]}
			""";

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
		stubModelResponse(VALID_SENTENCES);
		when(stories.save(any(AiStory.class))).thenAnswer(invocation -> invocation.getArgument(0));

		StoryDTO story = service.generateStory(7L, storyRequest());

		assertThat(story.getSentences()).singleElement().satisfies(result -> {
			assertThat(result.getText()).isEqualTo("Lan chần chừ ([[hesitate]]) rồi thì thầm ([[whisper]]) một câu đùa để xua tan sự ngượng ngùng ([[break the ice]]).");
			assertThat(result.getBlanks()).extracting(StoryDTO.StoryBlankDTO::getAnswer)
					.containsExactly("hesitate", "whisper", "break the ice");
		});
		assertThat(story.getTargetWords()).extracting(StoryDTO.TargetWordDTO::getWord)
				.containsExactly("hesitate", "whisper", "break the ice");
		verify(gateway).generateAndParse(any(), any(), contains("additionalProperties\" : false"), any());
	}

	@Test
	void savesPronunciationsFromTheSelectedTopicWhenPresent() {
		stubTopicPronunciations();
		stubModelResponse(VALID_SENTENCES);
		when(stories.save(any(AiStory.class))).thenAnswer(invocation -> {
			AiStory story = invocation.getArgument(0);
			assertThat(story.getTargetWordsJson()).contains("/ˈhezɪteɪt/", "/ˈwɪspər/");
			return story;
		});
		GenerateStoryRequest request = storyRequest();
		request.setTopicId(42L);

		assertThat(service.generateStory(7L, request).getTargetWords())
				.extracting(StoryDTO.TargetWordDTO::getPhonetic)
				.containsExactly("/ˈhezɪteɪt/", "/ˈwɪspər/", "");
	}

	@Test
	void readingAnOldStoryReplacesStoredAiPronunciations() {
		stubTopicPronunciations();
		AiStory oldStory = AiStory.builder().topicId(42L).targetWordsJson("""
				[{"word":"Hesitate","phonetic":"/old-ai-ipa/","meaning":"chần chừ"},
				 {"word":"break the ice","phonetic":"/old-ai-ipa/"}]
				""").build();
		when(stories.findByIdAndUserId(12L, 7L)).thenReturn(Optional.of(oldStory));

		assertThat(service.getStory(7L, 12L).getTargetWords())
				.extracting(StoryDTO.TargetWordDTO::getPhonetic)
				.containsExactly("/ˈhezɪteɪt/", "");
	}

	private void stubTopicPronunciations() {
		Topic topic = Topic.builder().id(42L).activeTemplate(Template.builder().id(8L).build())
				.collection(Collection.builder().type(CollectionType.SYSTEM).build()).build();
		when(topics.findById(42L)).thenReturn(Optional.of(topic));
		when(fields.findByTemplateId(8L)).thenReturn(List.of(TemplateField.builder()
				.schemaAttribute(SchemaAttribute.builder().id(4L).build()).semanticRole(SemanticRole.PHONETIC).build()));
		when(values.findFlatValuesByTopicIds(List.of(42L))).thenReturn(List.of(
				new Object[]{1L, 10L, "word", "hesitate"},
				new Object[]{1L, 3L, "ipa", "legacy value"},
				new Object[]{1L, 4L, "custom pronunciation field", "/ˈhezɪteɪt/"},
				new Object[]{2L, 10L, "word", "whisper"},
				new Object[]{2L, 3L, "ipa", "/ˈwɪspər/"},
				new Object[]{3L, 10L, "word", "break the ice"}));
	}

	@Test
	void retriesWhenTheModelOmitsTheVietnameseExpression() {
		when(users.findById(7L)).thenReturn(Optional.of(new User()));
		when(gateway.generateAndParse(any(), any(), any(), any())).thenAnswer(invocation -> {
			Function<String, Object> parse = invocation.getArgument(3);
			String prompt = invocation.getArgument(1);
			String response = prompt.contains("previous response failed validation")
					? VALID_SENTENCES : VALID_SENTENCES.replace("Lan chần chừ rồi", "Lan rồi");
			return new LlmGatewayService.ValidatedGeneration<>(parse.apply(response), "test", "test-model", 0L);
		});
		when(stories.save(any(AiStory.class))).thenAnswer(invocation -> invocation.getArgument(0));

		StoryDTO story = service.generateStory(7L, storyRequest());

		assertThat(story.getTotalBlanks()).isEqualTo(3);
		verify(gateway).generateAndParse(any(), contains("previous response failed validation"), any(), any());
	}

	@ParameterizedTest
	@MethodSource("invalidResponses")
	void rejectsStoriesWithInvalidAnnotations(String response, String error) {
		stubModelResponse(response);

		assertThatThrownBy(() -> service.generateStory(7L, storyRequest()))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining(error);
		verify(stories, never()).save(any(AiStory.class));
	}

	private static Stream<Arguments> invalidResponses() {
		return Stream.of(
				Arguments.of(VALID_SENTENCES.replace("{\"wordId\":3,\"span\":\"xua tan sự ngượng ngùng\"}, ", ""), "omitted target words"),
				Arguments.of(VALID_SENTENCES.replace("\"wordId\":3", "\"wordId\":4"), "unselected wordId"),
				Arguments.of(VALID_SENTENCES.replace("\"wordId\":2", "\"wordId\":1"), "repeated wordId"),
				Arguments.of(VALID_SENTENCES.replace("Lan chần chừ rồi", "Lan chần chừ rồi chần chừ"), "span is ambiguous"),
				Arguments.of(VALID_SENTENCES.replace("\"span\":\"thì thầm\"", "\"span\":\"chần chừ rồi\""), "overlapping spans"),
				Arguments.of(VALID_SENTENCES.replace("Lan chần chừ rồi", "Lan [[hesitate]] rồi"), "invalid Vietnamese sentence text")
		);
	}

	private GenerateStoryRequest storyRequest() {
		return GenerateStoryRequest.builder().words(List.of("hesitate", "whisper", "break the ice")).build();
	}

	private void stubModelResponse(String response) {
		when(users.findById(7L)).thenReturn(Optional.of(new User()));
		when(gateway.generateAndParse(any(), any(), any(), any())).thenAnswer(invocation -> {
			Function<String, Object> parse = invocation.getArgument(3);
			Object parsed = parse.apply(response);
			return new LlmGatewayService.ValidatedGeneration<>(parsed, "test", "test-model", 0L);
		});
	}
}
