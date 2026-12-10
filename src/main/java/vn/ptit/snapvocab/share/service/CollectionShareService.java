package vn.ptit.snapvocab.share.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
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
 * Chủ bộ từ bật chia sẻ để lấy mã. Tắt rồi bật lại sẽ cấp mã mới.
 * Khi nhập mã, người nhận có bản sao của bộ từ tại thời điểm nhập. Bản sao vẫn tồn tại nếu chủ tắt chia sẻ sau đó.
 */
@Service
@Slf4j
public class CollectionShareService {

	/** Số thẻ tối đa có thể sao chép trong một lần nhập mã. */
	public static final int MAX_CARDS = 5000;
	/** Giới hạn số lượt nhập mã sai trong một giờ. */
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

	// Các thao tác dành cho chủ bộ từ.

	/** Trả trạng thái chia sẻ và mã hiện có của bộ từ mà user sở hữu. */
	@Transactional(readOnly = true)
	public ShareStatusDTO status(Long userId, Long collectionId) {
		ownedCollection(userId, collectionId);
		return shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId)
				.map(CollectionShareService::toStatus)
				.orElseGet(ShareStatusDTO::off);
	}

	/** Bật chia sẻ. Nếu đã bật, giữ mã hiện tại và cập nhật tùy chọn sao chép hình ảnh. */
	@Transactional
	public ShareStatusDTO enable(Long userId, Long collectionId, Boolean includeImages) {
		Collection collection = ownedCollection(userId, collectionId);
		CollectionShare share = shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId).orElse(null);
		if (share == null) {
			share = new CollectionShare();
			share.setCollection(collection);
			share.setCode(newCode());
			share.setIncludeImages(Boolean.TRUE.equals(includeImages));
			log.info("User {} shares collection {}", userId, collectionId);
		} else if (includeImages != null) {
			share.setIncludeImages(includeImages);
		}
		return toStatus(shareRepository.save(share));
	}

	/** Đổi tùy chọn ảnh của mã đang dùng. Chỉ ảnh hưởng những lượt nhập sau. */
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

	/** Tắt mã chia sẻ. Các bản sao đã nhập vẫn thuộc người nhận. */
	@Transactional
	public void disable(Long userId, Long collectionId) {
		ownedCollection(userId, collectionId);
		shareRepository.findFirstByCollectionIdAndActiveTrue(collectionId).ifPresent(share -> {
			share.setActive(false);
			share.setRevokedAt(clock.instant());
			log.info("User {} stops sharing collection {} (code used {} times)", userId, collectionId,
					share.getImportCount());
		});
	}

	// Các thao tác xem trước và nhập của người nhận.

	/** Tra mã chia sẻ còn hoạt động và trả thông tin bộ từ để user xem trước khi nhập. */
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
	 * Nếu app gửi lại sau timeout, request sau chờ khóa bản ghi chia sẻ. READ_COMMITTED giúp nó đọc được
	 * bản sao mà request đầu vừa commit và trả SHARE_ALREADY_IMPORTED. Snapshot cũ của REPEATABLE READ
	 * có thể chưa thấy bản sao đó.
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
		// Ví dụ người học đã nhập bộ gốc 12 thành bộ riêng 39. Nếu 39 vẫn còn, trả thông tin bản sao đó thay vì tạo thêm.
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
		log.info("User {} imported collection {} as {} ({} topics, {} cards)", userId, source.getId(),
				copy.collection().getId(), copy.topicCount(), copy.cardCount());
		return new ShareImportResultDTO(copy.collection().getId(), copy.collection().getName(), copy.topicCount(),
				copy.cardCount());
	}

	// Tra mã chia sẻ và kiểm tra điều kiện nhập.

	private Collection ownedCollection(Long userId, Long collectionId) {
		Collection collection = collectionRepository.findById(collectionId)
				.orElseThrow(() -> new ResourceNotFoundException("Collection not found with id: " + collectionId));
		if (collection.getType() != CollectionType.USER || !isOwner(collection, userId)) {
			throw new ShareException(ShareErrorCode.COLLECTION_NOT_SHAREABLE,
					"Only the owner can share a learner collection");
		}
		return collection;
	}

	/** Mỗi lần không tìm thấy mã trong nội dung hoặc không có chia sẻ đang bật đều tính vào giới hạn. */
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

	/** Tìm bản sao bộ từ mà user đã nhập và vẫn còn giữ. */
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

	/** Chỉ trả tên để nhận ra chủ bộ từ khi xem trước và giữ email riêng tư. */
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
