package vn.ptit.snapvocab.share.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.share.domain.CollectionImport;
import vn.ptit.snapvocab.share.domain.CollectionShare;
import vn.ptit.snapvocab.share.dto.ShareImportResultDTO;
import vn.ptit.snapvocab.share.dto.SharePreviewDTO;
import vn.ptit.snapvocab.share.dto.ShareStatusDTO;
import vn.ptit.snapvocab.share.exception.ShareErrorCode;
import vn.ptit.snapvocab.share.exception.ShareException;
import vn.ptit.snapvocab.share.repository.CollectionImportRepository;
import vn.ptit.snapvocab.share.repository.CollectionShareRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.vocab.service.CollectionService;

/**
 * Sharing a learner's collection with a code. The owner turns sharing on and off; off then on gives a new code, and
 * learners who imported before keep their copies. Importing copies the collection as it is at that moment.
 */
@Service
public class CollectionShareService {

	private static final Logger LOG = LoggerFactory.getLogger(CollectionShareService.class);

	/** Biggest collection copied in one request. */
	public static final int MAX_CARDS = 5000;
	/** Unknown codes a learner may try per hour before lookups are refused. */
	public static final int MAX_FAILED_LOOKUPS_PER_HOUR = 20;
	private static final int CODE_ATTEMPTS = 10;
	private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyyMMddHH").withZone(ZoneOffset.UTC);

	private final CollectionShareRepository shareRepository;
	private final CollectionImportRepository importRepository;
	private final CollectionRepository collectionRepository;
	private final TopicRepository topicRepository;
	private final TopicItemRepository topicItemRepository;
	private final UserRepository userRepository;
	private final CollectionCopier copier;
	private final CollectionService collectionService;
	private final RedissonClient redissonClient;
	private final Clock clock;

	@Autowired
	public CollectionShareService(CollectionShareRepository shareRepository, CollectionImportRepository importRepository,
			CollectionRepository collectionRepository, TopicRepository topicRepository,
			TopicItemRepository topicItemRepository, UserRepository userRepository, CollectionCopier copier,
			CollectionService collectionService, RedissonClient redissonClient) {
		this(shareRepository, importRepository, collectionRepository, topicRepository, topicItemRepository,
				userRepository, copier, collectionService, redissonClient, Clock.systemUTC());
	}

	CollectionShareService(CollectionShareRepository shareRepository, CollectionImportRepository importRepository,
			CollectionRepository collectionRepository, TopicRepository topicRepository,
			TopicItemRepository topicItemRepository, UserRepository userRepository, CollectionCopier copier,
			CollectionService collectionService, RedissonClient redissonClient, Clock clock) {
		this.shareRepository = shareRepository;
		this.importRepository = importRepository;
		this.collectionRepository = collectionRepository;
		this.topicRepository = topicRepository;
		this.topicItemRepository = topicItemRepository;
		this.userRepository = userRepository;
		this.copier = copier;
		this.collectionService = collectionService;
		this.redissonClient = redissonClient;
		this.clock = clock;
	}

	// ------------------------------------------------------------------ owner

	@Transactional(readOnly = true)
	public ShareStatusDTO status(Long userId, Long collectionId) {
		ownedCollection(userId, collectionId);
		return shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId)
				.map(CollectionShareService::toStatus)
				.orElseGet(ShareStatusDTO::off);
	}

	/** Turns sharing on. Already on: keeps the code and only updates the image choice. */
	@Transactional
	public ShareStatusDTO enable(Long userId, Long collectionId, Boolean includeImages) {
		Collection collection = ownedCollection(userId, collectionId);
		CollectionShare share = shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId).orElse(null);
		if (share == null) {
			share = new CollectionShare();
			share.setCollection(collection);
			share.setCode(newCode());
			share.setIncludeImages(Boolean.TRUE.equals(includeImages));
			LOG.info("User {} shares collection {}", userId, collectionId);
		} else if (includeImages != null) {
			share.setIncludeImages(includeImages);
		}
		return toStatus(shareRepository.save(share));
	}

	/** Changes the image choice of the current code; applies to later imports only. */
	@Transactional
	public ShareStatusDTO update(Long userId, Long collectionId, Boolean includeImages) {
		ownedCollection(userId, collectionId);
		CollectionShare share = shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId)
				.orElseThrow(() -> new ShareException(ShareErrorCode.SHARE_NOT_FOUND, "Sharing is off"));
		if (includeImages != null) {
			share.setIncludeImages(includeImages);
		}
		return toStatus(share);
	}

	/** Turns sharing off: the code stops working; copies already made stay with their learners. */
	@Transactional
	public void disable(Long userId, Long collectionId) {
		ownedCollection(userId, collectionId);
		shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId).ifPresent(share -> {
			share.setActive(false);
			share.setRevokedAt(clock.instant());
			LOG.info("User {} stops sharing collection {} (code used {} times)", userId, collectionId,
					share.getImportCount());
		});
	}

	// ------------------------------------------------------------------ learner

	@Transactional(readOnly = true)
	public SharePreviewDTO preview(Long userId, String input) {
		CollectionShare share = findShare(userId, input);
		Collection collection = share.getCollection();
		List<Long> topicIds = topicIds(collection.getId());
		return new SharePreviewDTO(
				ShareCodes.display(share.getCode()),
				collection.getName(),
				ownerName(collection.getOwner()),
				topicIds.size(),
				topicIds.isEmpty() ? 0 : topicItemRepository.countByTopicIdIn(topicIds),
				share.isIncludeImages(),
				isOwner(collection, userId),
				existingCopy(userId, collection.getId()));
	}

	/**
	 * READ_COMMITTED: a second request for the same import (a retry after a client timeout) waits on the share lock,
	 * then sees the first one's copy and gets SHARE_ALREADY_IMPORTED. Under REPEATABLE READ it kept the snapshot from
	 * before the lock and made a second copy.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public ShareImportResultDTO importShare(Long userId, String input) {
		CollectionShare found = findShare(userId, input);
		CollectionShare share = shareRepository.findForUpdate(found.getId())
				.filter(CollectionShare::isActive)
				.orElseThrow(() -> new ShareException(ShareErrorCode.SHARE_NOT_FOUND, "Sharing was turned off"));
		Collection source = found.getCollection();
		if (isOwner(source, userId)) {
			throw new ShareException(ShareErrorCode.SHARE_OWN_COLLECTION, "This is the learner's own collection");
		}
		Long existing = existingCopy(userId, source.getId());
		if (existing != null) {
			throw new ShareException(ShareErrorCode.SHARE_ALREADY_IMPORTED, "The learner already has a copy",
					Map.of("collectionId", existing));
		}
		List<Long> topicIds = topicIds(source.getId());
		long cards = topicIds.isEmpty() ? 0 : topicItemRepository.countByTopicIdIn(topicIds);
		if (cards > MAX_CARDS) {
			throw new ShareException(ShareErrorCode.SHARE_TOO_LARGE, "Collection has " + cards + " cards",
					Map.of("limit", MAX_CARDS, "cardCount", cards));
		}

		User learner = userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
		CollectionCopier.Result copy = copier.copy(source, learner, share.isIncludeImages());

		CollectionImport record = new CollectionImport();
		record.setUser(userRepository.getReferenceById(userId));
		record.setShareId(share.getId());
		record.setSourceCollectionId(source.getId());
		record.setImportedCollectionId(copy.collection().getId());
		importRepository.save(record);
		shareRepository.incrementImportCount(share.getId());
		collectionService.evictUserCollectionsCache(userId);
		LOG.info("User {} imported collection {} as {} ({} topics, {} cards)", userId, source.getId(),
				copy.collection().getId(), copy.topicCount(), copy.cardCount());
		return new ShareImportResultDTO(copy.collection().getId(), copy.collection().getName(), copy.topicCount(),
				copy.cardCount());
	}

	// ------------------------------------------------------------------ helpers

	private Collection ownedCollection(Long userId, Long collectionId) {
		Collection collection = collectionRepository.findById(collectionId)
				.orElseThrow(() -> new ResourceNotFoundException("Collection not found with id: " + collectionId));
		if (collection.getType() != CollectionType.USER || !isOwner(collection, userId)) {
			throw new ShareException(ShareErrorCode.COLLECTION_NOT_SHAREABLE,
					"Only the owner can share a learner collection");
		}
		return collection;
	}

	/** Every miss (no code in the text, or no active share with it) counts towards the hourly limit. */
	private CollectionShare findShare(Long userId, String input) {
		RAtomicLong misses = redissonClient.getAtomicLong(
				"share:miss:" + userId + ":" + HOUR.format(clock.instant()));
		if (misses.get() >= MAX_FAILED_LOOKUPS_PER_HOUR) {
			throw new ShareException(ShareErrorCode.SHARE_TOO_MANY_ATTEMPTS, "Too many unknown codes",
					Map.of("limit", MAX_FAILED_LOOKUPS_PER_HOUR));
		}
		String code = ShareCodes.extract(input).orElse(null);
		CollectionShare share = code == null ? null : shareRepository.findActiveByCode(code).orElse(null);
		if (share == null) {
			misses.incrementAndGet();
			misses.expire(Duration.ofHours(2));
			throw code == null
					? new ShareException(ShareErrorCode.SHARE_CODE_INVALID, "No share code in the text")
					: new ShareException(ShareErrorCode.SHARE_NOT_FOUND, "No active share with this code");
		}
		return share;
	}

	/** The learner's copy of this collection that still exists, if any. */
	private Long existingCopy(Long userId, Long sourceCollectionId) {
		for (CollectionImport record : importRepository.findByUserIdAndSourceCollectionIdOrderByIdDesc(userId,
				sourceCollectionId)) {
			if (collectionRepository.existsById(record.getImportedCollectionId())) {
				return record.getImportedCollectionId();
			}
		}
		return null;
	}

	private List<Long> topicIds(Long collectionId) {
		return topicRepository.findByCollectionId(collectionId).stream().map(Topic::getId).toList();
	}

	private String newCode() {
		for (int i = 0; i < CODE_ATTEMPTS; i++) {
			String code = ShareCodes.generate();
			if (!shareRepository.existsByCode(code)) {
				return code;
			}
		}
		throw new IllegalStateException("Could not find a free share code");
	}

	private static boolean isOwner(Collection collection, Long userId) {
		return collection.getOwner() != null && collection.getOwner().getId().equals(userId);
	}

	/** First name only: the preview tells whose collection it is without exposing the email. */
	static String ownerName(User owner) {
		if (owner == null) {
			return null;
		}
		String first = owner.getFirstName() == null ? "" : owner.getFirstName().trim();
		if (!first.isEmpty()) {
			return first;
		}
		String last = owner.getLastName() == null ? "" : owner.getLastName().trim();
		return last.isEmpty() ? null : last;
	}

	private static ShareStatusDTO toStatus(CollectionShare share) {
		Instant created = share.getCreatedAt();
		return new ShareStatusDTO(share.isActive(), ShareCodes.display(share.getCode()), share.isIncludeImages(),
				share.getImportCount(), created);
	}
}
