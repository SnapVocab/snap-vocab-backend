package vn.ptit.snapvocab.vocab.service;

import java.util.ArrayList;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.dto.topic.DefaultTopicDTO;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * Lấy topic mặc định để lưu từ khi app chưa chọn được topic gần nhất.
 * <p>Tạo lúc dùng lần đầu để tài khoản cũ cũng có topic. User có thể đổi tên hoặc xóa như topic riêng thông thường.
 * Sau khi xóa, lần gọi tiếp theo sẽ tạo topic mặc định mới.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DefaultTopicService {

	/** Giữ liên kết với bộ từ cũ của các tài khoản đã có topic mặc định trước khi luồng đăng ký tạo bộ cá nhân. */
	static final String LEGACY_COLLECTION_NAME = "My vocabulary";
	static final String TOPIC_NAME = "New words";
	static final String TOPIC_TRANSLATION = "Từ mới";
	static final String DEFAULT_SCHEMA_CODE = "DEFAULT_ENGLISH";

	private final UserRepository userRepository;
	private final CollectionRepository collectionRepository;
	private final TopicRepository topicRepository;
	private final SchemaRepository schemaRepository;
	private final TemplateRepository templateRepository;
	private final CollectionService collectionService;

	/** Tìm topic mặc định của user, hoặc tạo trong bộ từ cá nhân khi gọi lần đầu. */
	@Transactional
	@CacheEvict(cacheNames = "topic-tree", allEntries = true)
	public DefaultTopicDTO getOrCreate(Long userId) {
		// Khóa bản ghi user trước khi đọc hoặc tạo để hai lượt lưu đầu tiên không sinh hai topic mặc định.
		User user = Economy.lockUser(userRepository, userId);

		Optional<Topic> existing = Optional.ofNullable(user.getDefaultTopicId())
				.flatMap(topicRepository::findById)
				.filter(topic -> ownsUserTopic(topic, userId));
		if (existing.isPresent()) {
			return toDto(existing.get());
		}

		// Dùng bộ từ cá nhân đã có từ lúc đăng ký để topic mặc định không tạo thêm một bộ Từ của tôi.
		Collection collection = findUserCollection(CollectionService.DEFAULT_USER_COLLECTION_NAME, userId)
				.or(() -> findUserCollection(LEGACY_COLLECTION_NAME, userId))
				.orElseGet(() -> {
					Collection created = collectionRepository.save(Collection.builder()
							.name(CollectionService.DEFAULT_USER_COLLECTION_NAME)
							.translation(CollectionService.DEFAULT_USER_COLLECTION_TRANSLATION)
							.type(CollectionType.USER)
							.owner(user)
							.build());
					collectionService.evictUserCollectionsCache(userId);
					return created;
				});

		Schema schema = schemaRepository.findByCode(DEFAULT_SCHEMA_CODE).orElse(null);
		Template template = schema == null ? null : templateRepository.findBySchemaIdAndIsDefaultTrue(schema.getId())
				.or(() -> templateRepository.findBySchemaId(schema.getId()).stream().findFirst())
				.orElse(null);

		Topic topic = topicRepository.save(Topic.builder()
				.collection(collection)
				.children(new ArrayList<>())
				.name(TOPIC_NAME)
				.translation(TOPIC_TRANSLATION)
				.schema(schema)
				.activeTemplate(template)
				.items(new ArrayList<>())
				.build());

		user.setDefaultTopicId(topic.getId());
		userRepository.save(user);
		log.info("Created default topic {} in collection {} for userId {}", topic.getId(), collection.getId(), userId);
		return toDto(topic);
	}

	private Optional<Collection> findUserCollection(String name, Long userId) {
		return collectionRepository.findFirstByNameAndOwnerId(name, userId)
				.filter(c -> c.getType() == CollectionType.USER);
	}

	private static boolean ownsUserTopic(Topic topic, Long userId) {
		Collection collection = topic.getCollection();
		return collection != null
				&& collection.getType() == CollectionType.USER
				&& collection.getOwner() != null
				&& userId.equals(collection.getOwner().getId());
	}

	private static DefaultTopicDTO toDto(Topic topic) {
		Collection collection = topic.getCollection();
		return new DefaultTopicDTO(
				collection.getId(),
				collection.getName(),
				collection.getTranslation(),
				topic.getId(),
				topic.getName(),
				topic.getTranslation(),
				topic.getActiveTemplate() == null ? null : topic.getActiveTemplate().getId());
	}
}
