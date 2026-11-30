package vn.ptit.snapvocab.share.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemAttributeRow;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.vocab.service.SchemaCopier;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CollectionCopierTest {

	@Mock
	private CollectionRepository collectionRepository;
	@Mock
	private TopicRepository topicRepository;
	@Mock
	private TopicItemRepository topicItemRepository;
	@Mock
	private SchemaCopier schemaCopier;
	@Mock
	private CardRowWriter rowWriter;
	@Mock
	private EntityManager entityManager;

	private CollectionCopier copier;
	private final AtomicLong ids = new AtomicLong(5000);
	private final List<Topic> savedTopics = new ArrayList<>();
	private final List<Long> itemTopics = new ArrayList<>();
	private final List<CardRowWriter.GroupRow> groupRows = new ArrayList<>();
	private final List<CardRowWriter.ValueRow> valueRows = new ArrayList<>();

	// Source: "Kitchen" by owner 1. "Things" (system schema) holds "Cups" and "Pans" (owner's own schema).
	private final User owner = User.builder().id(1L).firstName("Trọng").password("x").build();
	private final User learner = User.builder().id(2L).firstName("An").password("x").build();
	private final Collection source = Collection.builder().id(1L).name("Kitchen").type(CollectionType.USER)
			.owner(owner).build();
	private final Schema systemSchema = Schema.builder().id(100L).isSystem(true).build();
	private final Template systemTemplate = Template.builder().id(101L).schema(systemSchema).build();
	private final Schema ownSchema = Schema.builder().id(200L).isSystem(false).user(owner).build();
	private final Template ownTemplate = Template.builder().id(201L).schema(ownSchema).build();
	private final Topic things = Topic.builder().id(10L).name("Things").collection(source).schema(systemSchema)
			.activeTemplate(systemTemplate).build();
	private final Topic cups = Topic.builder().id(11L).name("Cups").collection(source).parent(things)
			.schema(ownSchema).activeTemplate(ownTemplate).build();
	private final Topic pans = Topic.builder().id(12L).name("Pans").collection(source).parent(things)
			.schema(ownSchema).activeTemplate(ownTemplate).build();

	private final Schema ownSchemaCopy = Schema.builder().id(300L).isSystem(false).user(learner).build();
	private final Template ownTemplateCopy = Template.builder().id(301L).schema(ownSchemaCopy).build();
	private final SchemaAttributeGroup groupCopy = SchemaAttributeGroup.builder().id(310L).build();
	private final SchemaAttribute wordCopy = SchemaAttribute.builder().id(320L).build();
	private final SchemaAttribute imageCopy = SchemaAttribute.builder().id(321L).build();

	@BeforeEach
	void setUp() {
		copier = new CollectionCopier(collectionRepository, topicRepository, topicItemRepository, schemaCopier,
				rowWriter, entityManager);
		when(collectionRepository.existsByNameAndOwnerId(anyString(), anyLong())).thenReturn(false);
		when(collectionRepository.save(any())).thenAnswer(inv -> {
			Collection c = inv.getArgument(0);
			c.setId(ids.incrementAndGet());
			return c;
		});
		// Children listed before their parent: the copier must still copy the parent first.
		when(topicRepository.findByCollectionId(1L)).thenReturn(List.of(pans, cups, things));
		when(topicRepository.save(any())).thenAnswer(inv -> {
			Topic t = inv.getArgument(0);
			t.setId(ids.incrementAndGet());
			savedTopics.add(t);
			return t;
		});
		when(schemaCopier.copy(ownSchema, learner)).thenReturn(new SchemaCopier.Copy(ownSchemaCopy,
				Map.of(201L, groupCopy), Map.of(202L, wordCopy, 203L, imageCopy), Map.of(201L, ownTemplateCopy)));

		when(topicItemRepository.findIdsAndTopicIds(anyCollection())).thenReturn(List.of(
				new Object[] { 1000L, 10L }, new Object[] { 1001L, 11L }));
		when(topicItemRepository.findAttributeRows(anyList())).thenReturn(List.of(
				row(1000L, 50L, 9000L, 60L, DataType.TEXT, "cup"),
				row(1001L, 201L, 9001L, 202L, DataType.TEXT, "kettle"),
				row(1001L, 201L, 9001L, 203L, DataType.IMAGE, "https://img.example/kettle.png")));
		when(rowWriter.insertItems(anyList(), any())).thenAnswer(inv -> {
			List<Long> topicIds = inv.getArgument(0);
			itemTopics.addAll(topicIds);
			return topicIds.stream().map(t -> ids.incrementAndGet()).toList();
		});
		when(rowWriter.insertGroups(anyList())).thenAnswer(inv -> {
			List<CardRowWriter.GroupRow> rows = inv.getArgument(0);
			groupRows.addAll(rows);
			return rows.stream().map(r -> ids.incrementAndGet()).toList();
		});
		doAnswer(inv -> {
			valueRows.addAll(inv.<List<CardRowWriter.ValueRow>>getArgument(0));
			return null;
		}).when(rowWriter).insertValues(anyList(), any());
	}

	private static TopicItemAttributeRow row(long item, long group, long instance, long attribute, DataType type,
			String value) {
		return TopicItemAttributeRow.builder().topicItemId(item).groupId(group).groupInstanceId(instance)
				.groupInstancePosition((short) 1).attributeId(attribute).dataType(type).value(value).build();
	}

	private Topic savedTopic(String name) {
		return savedTopics.stream().filter(t -> t.getName().equals(name)).findFirst().orElseThrow();
	}

	@Test
	void copiesTheTreeParentFirstIntoANewCollectionOfTheLearner() {
		CollectionCopier.Result result = copier.copy(source, learner, true);

		assertThat(result.collection().getOwner()).isSameAs(learner);
		assertThat(result.collection().getType()).isEqualTo(CollectionType.USER);
		assertThat(result.topicCount()).isEqualTo(3);
		assertThat(result.cardCount()).isEqualTo(2);
		assertThat(savedTopics.get(0).getName()).isEqualTo("Things");
		assertThat(savedTopic("Cups").getParent()).isSameAs(savedTopic("Things"));
		assertThat(savedTopic("Pans").getParent()).isSameAs(savedTopic("Things"));
		assertThat(savedTopics).allSatisfy(t -> assertThat(t.getCollection()).isSameAs(result.collection()));
	}

	@Test
	void sharesSystemSchemasAndCopiesTheOwnersSchemaOnceWithItsTemplates() {
		copier.copy(source, learner, true);

		verify(schemaCopier, times(1)).copy(ownSchema, learner);
		assertThat(savedTopic("Things").getSchema()).isSameAs(systemSchema);
		assertThat(savedTopic("Things").getActiveTemplate()).isSameAs(systemTemplate);
		assertThat(savedTopic("Cups").getSchema()).isSameAs(ownSchemaCopy);
		assertThat(savedTopic("Cups").getActiveTemplate()).isSameAs(ownTemplateCopy);
		assertThat(savedTopic("Pans").getActiveTemplate()).isSameAs(ownTemplateCopy);
	}

	@Test
	void cardsGoIntoTheCopiedTopicsAndFollowTheCopiedFieldsWithImagesWhenAsked() {
		copier.copy(source, learner, true);

		// Card 1000 sits in "Things" (system schema), card 1001 in "Cups" (owner's schema).
		assertThat(itemTopics).containsExactly(savedTopic("Things").getId(), savedTopic("Cups").getId());
		assertThat(groupRows).extracting(CardRowWriter.GroupRow::definitionId).containsExactly(50L, 310L);
		assertThat(valueRows).extracting(CardRowWriter.ValueRow::attributeId).containsExactly(60L, 320L, 321L);
		assertThat(valueRows).extracting(CardRowWriter.ValueRow::value)
				.containsExactly("cup", "kettle", "https://img.example/kettle.png");
		// Each value belongs to the new group of its card.
		assertThat(valueRows.get(1).groupId()).isEqualTo(valueRows.get(2).groupId())
				.isNotEqualTo(valueRows.get(0).groupId());
	}

	@Test
	void leavesImagesOutWhenTheOwnerSharedWithoutThem() {
		copier.copy(source, learner, false);

		assertThat(valueRows).extracting(CardRowWriter.ValueRow::value).containsExactly("cup", "kettle");
	}

	@Test
	void namesTheCopyAfterTheOriginalWithoutClashingWithTheLearnersCollections() {
		when(collectionRepository.existsByNameAndOwnerId("Kitchen", 2L)).thenReturn(true);
		when(collectionRepository.existsByNameAndOwnerId("Kitchen (2)", 2L)).thenReturn(true);

		assertThat(copier.copy(source, learner, true).collection().getName()).isEqualTo("Kitchen (3)");
	}
}
