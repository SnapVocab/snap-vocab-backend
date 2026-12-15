package vn.ptit.snapvocab.vocab.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.audit.domain.dto.AuditChange;
import vn.ptit.snapvocab.audit.domain.dto.AuditTarget;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditTargetType;
import vn.ptit.snapvocab.audit.service.AdminAuditService;
import vn.ptit.snapvocab.audit.service.AuditDiff;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.vocab.domain.dto.collection.CollectionDTO;
import vn.ptit.snapvocab.vocab.domain.dto.collection.CreateCollectionDTO;
import vn.ptit.snapvocab.vocab.domain.dto.collection.UpdateCollectionDTO;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.exception.CollectionBusyException;
import vn.ptit.snapvocab.vocab.exception.CollectionHasLearningDataException;
import vn.ptit.snapvocab.vocab.domain.mapper.CollectionMapper;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.common.constant.CacheConstants;
import vn.ptit.snapvocab.common.exception.ResourceAlreadyExistException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Quản lý bộ từ cá nhân và hệ thống, từ phân quyền đọc ghi đến cache và audit admin. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class CollectionService {

	public static final String DEFAULT_USER_COLLECTION_NAME = "Bộ từ của tôi";
	public static final String DEFAULT_USER_COLLECTION_TRANSLATION = "My Vocabulary";

	/** Các trường được đưa vào danh sách thay đổi khi ghi audit bộ từ. */
	private static final List<String> AUDIT_FIELDS = List.of("name", "translation");
	private static final List<String> DELETE_FIELDS = List.of("name", "topicCount", "itemCount");

	private final CollectionMapper collectionMapper;
	private final CollectionRepository collectionRepository;
	private final UserRepository userRepository;
	private final CacheManager cacheManager;
	private final TopicRepository topicRepository;
	private final TopicItemRepository topicItemRepository;
	private final AdminAuditService audit;
	private final ObjectMapper objectMapper;
    private final vn.ptit.snapvocab.study.repository.CollectionStudySettingsRepository collectionStudySettingsRepository;
    private final vn.ptit.snapvocab.study.repository.StudyDailyCardRepository studyDailyCardRepository;
    private final vn.ptit.snapvocab.study.repository.StudyDailyProgressRepository studyDailyProgressRepository;
    private final vn.ptit.snapvocab.study.repository.StudyQueueRepository studyQueueRepository;

	/**
	 * Ghi audit khi thay đổi bộ từ hệ thống hoặc khi admin sửa bộ từ của người học.
	 * Người học sửa bộ từ của mình không đi qua audit admin.
	 */
	static boolean auditable(Collection c) {
		if (c.getType() == CollectionType.SYSTEM) {
			return true;
		}
		Long me = SecurityUtils.getCurrentUserId().orElse(null);
		return SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN)
				&& c.getOwner() != null && !c.getOwner().getId().equals(me);
	}

	private static AuditTarget target(Collection c) {
		return AuditTarget.of(AuditTargetType.COLLECTION, c.getId(), c.getName(), null);
	}

	/**
	 * Lấy bộ từ hệ thống cùng bộ từ riêng của user. Thiếu userId thì chỉ trả bộ hệ thống.
	 * Cache lưu theo user để thay đổi bộ từ riêng chỉ cần làm mới danh sách của chủ bộ từ.
	 */
	@Cacheable(
			cacheNames = CacheConstants.USER_COLLECTIONS,
			key = "#userId != null ? #userId.toString() : 'public'"
	)
	/** Gộp bộ từ công khai và bộ từ riêng user có thể đọc. */
	public List<CollectionDTO> getAllCollections(Long userId) {
		log.info("Fetching all collections for userId: {}", userId);
		List<Collection> collections;
		if (userId != null) {
			collections = this.collectionRepository.findByTypeOrOwnerId(CollectionType.SYSTEM, userId);
		} else {
			collections = this.collectionRepository.findByType(CollectionType.SYSTEM);
		}
		return collections.stream()
				.map(collectionMapper::toDto)
				.collect(Collectors.toList());
	}

	/**
	 * Lấy danh sách bộ từ hệ thống được công khai.
	 */
	public List<CollectionDTO> getSystemCollections() {
		return this.collectionRepository.findByType(CollectionType.SYSTEM).stream()
				.map(collectionMapper::toDto)
				.collect(Collectors.toList());
	}

	/**
	 * Lấy danh sách bộ từ thuộc user hiện tại.
	 */
	public List<CollectionDTO> getMyCollections(Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to view user collections");
		}
		return this.collectionRepository.findByOwnerId(userId).stream()
				.map(collectionMapper::toDto)
				.collect(Collectors.toList());
	}

	/**
	 * Tìm bộ từ theo ID và kiểm tra quyền đọc trước khi trả.
	 */
	public CollectionDTO getCollectionById(Long collectionId, Long userId) {
		Collection collection = this.collectionRepository.findById(collectionId)
				.orElseThrow(
						() -> new ResourceNotFoundException("Collection not found with id: " + collectionId));

		validateCollectionReadAccess(collection, userId);

		return collectionMapper.toDto(collection);
	}

	/**
	 * Tạo bộ từ mặc định khi user đăng ký hoặc kích hoạt. Dùng lại bộ từ có sẵn nếu user đã sở hữu bộ từ.
	 */
	@Transactional
	public CollectionDTO ensureDefaultUserCollection(User user) {
		if (user == null || user.getId() == null) {
			return null;
		}
		List<Collection> existing = this.collectionRepository.findByOwnerId(user.getId());
		if (!existing.isEmpty()) {
			return collectionMapper.toDto(existing.get(0));
		}
		Collection collection = Collection.builder()
				.name(DEFAULT_USER_COLLECTION_NAME)
				.translation(DEFAULT_USER_COLLECTION_TRANSLATION)
				.type(CollectionType.USER)
				.owner(user)
				.build();
		Collection saved = this.collectionRepository.save(collection);
		evictUserCollectionsCache(user.getId());
		log.info("Created default personal collection ID={} for user ID={}", saved.getId(), user.getId());
		return collectionMapper.toDto(saved);
	}

	/**
	 * Tạo bộ từ USER cho người gọi hoặc bộ từ SYSTEM nếu người gọi là admin.
	 * Bộ từ hệ thống xuất hiện trong nhiều danh sách, nên phải xóa toàn bộ cache danh sách sau khi tạo.
	 */
	@Transactional
	public CollectionDTO createCollection(CreateCollectionDTO createCollectionDTO, Long userId) {
		// Mặc định tạo bộ từ USER thuộc người gọi. Chỉ admin được tạo bộ từ SYSTEM.
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to create a collection");
		}

		User currentUser = this.userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

		CollectionType type = createCollectionDTO.getType() != null
				? createCollectionDTO.getType()
				: CollectionType.USER;

		if (type == CollectionType.SYSTEM) {
			if (!SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN)) {
				throw new AccessDeniedException("Only administrators can create system collections");
			}

			if (this.collectionRepository.existsByNameAndType(createCollectionDTO.getName(),
					CollectionType.SYSTEM)) {
				throw new ResourceAlreadyExistException(
						"System collection with name '" + createCollectionDTO.getName() + "' already exists");
			}

			Collection collection = Collection.builder()
					.name(createCollectionDTO.getName())
					.translation(createCollectionDTO.getTranslation())
					.type(CollectionType.SYSTEM)
					.owner(null)
					.build();

			Collection saved = this.collectionRepository.save(collection);
			CollectionDTO dto = collectionMapper.toDto(saved);
			audit.record(AuditAction.COLLECTION_CREATED, target(saved), AuditDiff.of(objectMapper, null, dto, AUDIT_FIELDS),
					null, null, null);
			evictAllUserCollectionsCache();
			log.info("Created system collection ID: {}", saved.getId());
			return dto;
		} else {
			if (this.collectionRepository.existsByNameAndOwnerId(createCollectionDTO.getName(), userId)) {
				throw new ResourceAlreadyExistException(
						"You already have a collection named '" + createCollectionDTO.getName() + "'");
			}

			Collection collection = Collection.builder()
					.name(createCollectionDTO.getName())
					.translation(createCollectionDTO.getTranslation())
					.type(CollectionType.USER)
					.owner(currentUser)
					.build();

			Collection saved = this.collectionRepository.save(collection);
			evictUserCollectionsCache(userId);
			log.info("Created user collection ID: {} for userId: {}", saved.getId(), userId);
			return collectionMapper.toDto(saved);
		}
	}

	/**
	 * Cập nhật tên và bản dịch của bộ từ. Bộ SYSTEM cần admin, bộ USER cần chủ sở hữu hoặc admin.
	 * Làm mới cache của mọi user nếu sửa bộ hệ thống, hoặc chỉ cache của chủ bộ từ nếu sửa bộ riêng.
	 */
	@Transactional
	public CollectionDTO updateCollection(Long collectionId, UpdateCollectionDTO updateCollectionDTO,
			Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to update a collection");
		}

		Collection collection = this.collectionRepository.findById(collectionId)
				.orElseThrow(
						() -> new ResourceNotFoundException("Collection not found with id: " + collectionId));

		if (collection.getType() == CollectionType.SYSTEM) {
			if (!SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN)) {
				throw new AccessDeniedException("Only administrators can update system collections");
			}
		} else {
			validateCollectionWriteAccess(collection, userId);
		}
		CollectionDTO before = collectionMapper.toDto(collection);
		collection.setName(updateCollectionDTO.getName());
		collection.setTranslation(updateCollectionDTO.getTranslation());
		Collection updated = this.collectionRepository.save(collection);
		CollectionDTO after = collectionMapper.toDto(updated);
		if (auditable(updated)) {
			List<AuditChange> changes = AuditDiff.of(objectMapper, before, after, AUDIT_FIELDS);
			if (!changes.isEmpty()) {
				audit.record(AuditAction.COLLECTION_UPDATED, target(updated), changes, null, null, null);
			}
		}
		if (collection.getType() == CollectionType.SYSTEM) {
			evictAllUserCollectionsCache();
		} else {
			evictUserCollectionsCache(collection.getOwner() != null ? collection.getOwner().getId() : userId);
		}
		return after;
	}

	/**
	 * Bảo vệ dữ liệu học khi xóa bộ SYSTEM. Khóa bộ từ, topic và item trước khi dò lịch ôn, thiết lập học và quiz.
	 * Nếu job học hoặc tạo quiz đã giữ khóa, báo COLLECTION_BUSY để admin thử lại. Nếu đã có dữ liệu học, từ chối xóa.
	 */
	private void ensureNoLearningData(Long collectionId) {
		try {
			collectionRepository.lockForDelete(collectionId);
			collectionRepository.lockTopicsForDelete(collectionId);
			collectionRepository.lockItemsForDelete(collectionId);
		} catch (PessimisticLockingFailureException e) {
			throw new CollectionBusyException();
		}
		Set<Long> learners = new HashSet<>();
		learners.addAll(collectionRepository.findFsrsLearners(collectionId));
		learners.addAll(collectionRepository.findDailyCardLearners(collectionId));
		learners.addAll(collectionRepository.findDailyProgressLearners(collectionId));
		learners.addAll(collectionRepository.findStudySettingsLearners(collectionId));
		learners.addAll(collectionRepository.findQuizLearners(collectionId));
		if (!learners.isEmpty() || collectionRepository.countQuizQuestions(collectionId) > 0) {
			throw new CollectionHasLearningDataException(learners.size());
		}
	}

	/**
	 * Xóa bộ từ theo quyền của người gọi. Với bộ SYSTEM, kiểm tra dữ liệu học sau khi lấy khóa.
	 * READ_COMMITTED giúp các truy vấn sau khóa thấy được dữ liệu mà transaction trước vừa ghi.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public void deleteCollection(Long collectionId, Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to delete a collection");
		}

		Collection collection = this.collectionRepository.findById(collectionId)
				.orElseThrow(
						() -> new ResourceNotFoundException("Collection not found with id: " + collectionId));

		if (collection.getType() != CollectionType.SYSTEM) {
			validateCollectionWriteAccess(collection, userId);
		} else if (!SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN)) {
			throw new AccessDeniedException("Only administrators can delete system collections");
		} else {
			ensureNoLearningData(collectionId);
		}
		if (auditable(collection)) {
			List<Long> topicIds = topicRepository.findByCollectionId(collectionId).stream().map(Topic::getId).toList();
			Map<String, Object> snapshot = new LinkedHashMap<>();
			snapshot.put("name", collection.getName());
			snapshot.put("topicCount", topicIds.size());
			snapshot.put("itemCount", topicIds.isEmpty() ? 0 : topicItemRepository.countByTopicIdIn(topicIds));
			audit.record(AuditAction.COLLECTION_DELETED, target(collection),
					AuditDiff.of(objectMapper, snapshot, null, DELETE_FIELDS), null, null, null);
		}

        // Xóa các thiết lập học gắn với collection trước khi xóa bản ghi bộ từ.
        collectionStudySettingsRepository.deleteByCollectionId(collectionId);
        studyDailyCardRepository.deleteAllByCollectionId(collectionId);
        studyDailyProgressRepository.deleteAllByCollectionId(collectionId);
        studyQueueRepository.deleteAllByCollectionId(collectionId);
        if (collection.getType() == CollectionType.SYSTEM) {
            this.collectionRepository.delete(collection);
			evictAllUserCollectionsCache();
			evictTopicTreeCache(collectionId);
			log.info("Deleted system collection ID: {}", collectionId);
		} else {
			Long ownerId = collection.getOwner() != null ? collection.getOwner().getId() : userId;
			this.collectionRepository.delete(collection);
			evictUserCollectionsCache(ownerId);
			evictTopicTreeCache(collectionId);
			log.info("Deleted user collection ID: {} for userId: {}", collectionId, ownerId);
		}
	}

	/**
	 * Xóa cache danh sách bộ từ của một user theo cả key số và key chuỗi.
	 */
	public void evictUserCollectionsCache(Long userId) {
		if (userId == null) {
			return;
		}
		Cache cache = this.cacheManager.getCache(CacheConstants.USER_COLLECTIONS);
		if (cache != null) {
			cache.evict(userId.toString());
			cache.evict(userId);
			log.info("Evicted collections cache for user ID: {}", userId);
		}
	}

	/**
	 * Xóa cache danh sách bộ từ của mọi user khi thay đổi bộ từ hệ thống.
	 */
	public void evictAllUserCollectionsCache() {
		Cache cache = this.cacheManager.getCache(CacheConstants.USER_COLLECTIONS);
		if (cache != null) {
			cache.clear();
			log.info("Cleared all collections cache due to system collection modification");
		}
	}

	/**
	 * Xóa cache cây topic của một bộ từ theo cả key số và key chuỗi.
	 */
	public void evictTopicTreeCache(Long collectionId) {
		if (collectionId == null) {
			return;
		}
		Cache cache = this.cacheManager.getCache(CacheConstants.TOPIC_TREE);
		if (cache != null) {
			cache.evict(collectionId);
			cache.evict(collectionId.toString());
			log.info("Evicted topic tree cache for collection ID: {}", collectionId);
		}
	}

	/** Bộ từ riêng chỉ mở cho chủ sở hữu hoặc admin. Bộ từ hệ thống được đọc công khai. */
	private void validateCollectionReadAccess(Collection collection, Long userId) {
		if (collection.getType() == CollectionType.USER) {
			if (userId == null) {
				throw new AccessDeniedException(
						"Authentication required to access this private collection");
			}
			boolean isOwner =
					collection.getOwner() != null && collection.getOwner().getId().equals(userId);
			boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
			if (!isOwner && !isAdmin) {
				throw new AccessDeniedException("You do not have permission to access this collection");
			}
		}
	}

	/** Kiểm tra user đã xác thực và là chủ bộ từ hoặc admin trước khi thay đổi. */
	private void validateCollectionWriteAccess(Collection collection, Long userId) {
		if (userId == null) {
			throw new AccessDeniedException("Authentication required to modify this collection");
		}
		boolean isOwner = collection.getOwner() != null && collection.getOwner().getId().equals(userId);
		boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
		if (!isOwner && !isAdmin) {
			throw new AccessDeniedException("You do not have permission to modify this collection");
		}
	}

}

