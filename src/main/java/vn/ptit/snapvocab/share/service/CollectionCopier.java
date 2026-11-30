package vn.ptit.snapvocab.share.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemAttributeRow;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.vocab.service.SchemaCopier;

/**
 * Copies a collection for another learner, as it is now: topics (subtopics under the same parents), their schemas
 * and templates, and the cards. A system schema is shared as is; a schema the owner made is copied once, with all
 * its templates, and the cards follow the copy. Nothing about the owner's learning comes along (review history,
 * mnemonics), and neither does the card frame, which is the owner's equipped item, not part of a template.
 * Runs inside the caller's transaction.
 */
@Component
public class CollectionCopier {

	static final int ITEM_BATCH = 500;

	public record Result(Collection collection, int topicCount, long cardCount) {
	}

	private final CollectionRepository collectionRepository;
	private final TopicRepository topicRepository;
	private final TopicItemRepository topicItemRepository;
	private final SchemaCopier schemaCopier;
	private final CardRowWriter rowWriter;
	private final EntityManager entityManager;

	public CollectionCopier(CollectionRepository collectionRepository, TopicRepository topicRepository,
			TopicItemRepository topicItemRepository, SchemaCopier schemaCopier, CardRowWriter rowWriter,
			EntityManager entityManager) {
		this.collectionRepository = collectionRepository;
		this.topicRepository = topicRepository;
		this.topicItemRepository = topicItemRepository;
		this.schemaCopier = schemaCopier;
		this.rowWriter = rowWriter;
		this.entityManager = entityManager;
	}

	public Result copy(Collection source, User newOwner, boolean includeImages) {
		Collection target = collectionRepository.save(Collection.builder()
				.name(freeName(source.getName(), newOwner.getId()))
				.translation(source.getTranslation())
				.type(CollectionType.USER)
				.owner(newOwner)
				.build());

		List<Topic> sourceTopics = parentsFirst(topicRepository.findByCollectionId(source.getId()));
		Map<Long, SchemaCopier.Copy> schemaCopies = new HashMap<>();
		Map<Long, Topic> topicCopies = new LinkedHashMap<>();
		for (Topic topic : sourceTopics) {
			Schema schema = topic.getSchema();
			SchemaCopier.Copy schemaCopy = schema == null || schema.isSystem() ? null
					: schemaCopies.computeIfAbsent(schema.getId(), id -> schemaCopier.copy(schema, newOwner));
			Template template = schemaCopy == null ? topic.getActiveTemplate()
					: SchemaCopier.templateFor(schemaCopy, topic.getActiveTemplate());
			Topic copy = Topic.builder()
					.collection(target)
					.parent(topic.getParent() == null ? null : topicCopies.get(topic.getParent().getId()))
					.name(topic.getName())
					.translation(topic.getTranslation())
					.description(topic.getDescription())
					.descriptionTranslation(topic.getDescriptionTranslation())
					.schema(schemaCopy == null ? schema : schemaCopy.schema())
					.activeTemplate(template)
					.build();
			topicCopies.put(topic.getId(), topicRepository.save(copy));
		}

		long cards = copyCards(sourceTopics, topicCopies, schemaCopies, includeImages);
		return new Result(target, topicCopies.size(), cards);
	}

	private long copyCards(List<Topic> sourceTopics, Map<Long, Topic> topicCopies,
			Map<Long, SchemaCopier.Copy> schemaCopies, boolean includeImages) {
		// Topics and copied schemas must be in the database before their cards are written with plain JDBC.
		entityManager.flush();
		Map<Long, Topic> sourceById = new HashMap<>();
		sourceTopics.forEach(t -> sourceById.put(t.getId(), t));
		List<Object[]> ids = topicItemRepository.findIdsAndTopicIds(sourceById.keySet());
		Instant now = Instant.now();
		for (int from = 0; from < ids.size(); from += ITEM_BATCH) {
			List<Object[]> batch = ids.subList(from, Math.min(from + ITEM_BATCH, ids.size()));
			Map<Long, List<TopicItemAttributeRow>> rowsByItem = new HashMap<>();
			for (TopicItemAttributeRow row : topicItemRepository.findAttributeRows(
					batch.stream().map(r -> (Long) r[0]).toList())) {
				rowsByItem.computeIfAbsent(row.getTopicItemId(), k -> new ArrayList<>()).add(row);
			}

			List<Long> newItemIds = rowWriter.insertItems(
					batch.stream().map(r -> topicCopies.get((Long) r[1]).getId()).toList(), now);

			// One group row per source group instance, in reading order; its values wait for the group's new id.
			List<CardRowWriter.GroupRow> groups = new ArrayList<>();
			List<List<PendingValue>> valuesPerGroup = new ArrayList<>();
			for (int i = 0; i < batch.size(); i++) {
				Topic sourceTopic = sourceById.get((Long) batch.get(i)[1]);
				SchemaCopier.Copy schemaCopy = sourceTopic.getSchema() == null ? null
						: schemaCopies.get(sourceTopic.getSchema().getId());
				Map<Long, List<TopicItemAttributeRow>> byInstance = new LinkedHashMap<>();
				for (TopicItemAttributeRow row : rowsByItem.getOrDefault((Long) batch.get(i)[0], List.of())) {
					if (row.getDataType() == DataType.IMAGE && !includeImages) {
						continue;
					}
					byInstance.computeIfAbsent(row.getGroupInstanceId(), k -> new ArrayList<>()).add(row);
				}
				for (List<TopicItemAttributeRow> instance : byInstance.values()) {
					TopicItemAttributeRow first = instance.get(0);
					groups.add(new CardRowWriter.GroupRow(newItemIds.get(i), groupId(first.getGroupId(), schemaCopy),
							first.getGroupInstancePosition()));
					valuesPerGroup.add(instance.stream()
							.map(row -> new PendingValue(attributeId(row.getAttributeId(), schemaCopy), row.getValue()))
							.toList());
				}
			}

			List<Long> newGroupIds = rowWriter.insertGroups(groups);
			List<CardRowWriter.ValueRow> values = new ArrayList<>();
			for (int g = 0; g < newGroupIds.size(); g++) {
				for (PendingValue value : valuesPerGroup.get(g)) {
					values.add(new CardRowWriter.ValueRow(newGroupIds.get(g), value.attributeId(), value.value()));
				}
			}
			rowWriter.insertValues(values, now);
		}
		return ids.size();
	}

	private record PendingValue(long attributeId, String value) {
	}

	/** A system schema's group is shared as is; an owner's schema maps to its copy. */
	private static long groupId(Long sourceId, SchemaCopier.Copy schemaCopy) {
		return schemaCopy == null ? sourceId : schemaCopy.groups().get(sourceId).getId();
	}

	private static long attributeId(Long sourceId, SchemaCopier.Copy schemaCopy) {
		return schemaCopy == null ? sourceId : schemaCopy.attributes().get(sourceId).getId();
	}

	/** "Body and Health", or "Body and Health (2)" when the learner already has one by that name. */
	String freeName(String name, Long ownerId) {
		if (!collectionRepository.existsByNameAndOwnerId(name, ownerId)) {
			return name;
		}
		for (int n = 2; ; n++) {
			String candidate = name + " (" + n + ")";
			if (!collectionRepository.existsByNameAndOwnerId(candidate, ownerId)) {
				return candidate;
			}
		}
	}

	/** A parent is always copied before its subtopics, so they can point at its copy. */
	static List<Topic> parentsFirst(List<Topic> topics) {
		List<Topic> sorted = new ArrayList<>(topics);
		sorted.sort(Comparator.comparingInt(CollectionCopier::depth).thenComparing(Topic::getId));
		return sorted;
	}

	private static int depth(Topic topic) {
		int depth = 0;
		for (Topic parent = topic.getParent(); parent != null; parent = parent.getParent()) {
			depth++;
		}
		return depth;
	}
}
