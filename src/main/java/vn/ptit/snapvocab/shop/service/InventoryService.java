package vn.ptit.snapvocab.shop.service;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.service.MissionFacts;
import vn.ptit.snapvocab.mission.service.MissionTracker;
import vn.ptit.snapvocab.progress.service.StreakFreezeService;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.shop.domain.BoosterActivation;
import vn.ptit.snapvocab.shop.domain.UserItem;
import vn.ptit.snapvocab.shop.domain.dto.ActivationResultDTO;
import vn.ptit.snapvocab.shop.domain.dto.EquipmentDTO;
import vn.ptit.snapvocab.shop.domain.dto.EquippedDTO;
import vn.ptit.snapvocab.shop.domain.dto.InventoryDTO;
import vn.ptit.snapvocab.shop.domain.dto.ItemConfig;
import vn.ptit.snapvocab.shop.domain.dto.ShopEvents;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.shop.repository.BoosterActivationRepository;
import vn.ptit.snapvocab.shop.repository.UserItemRepository;

/** Đọc kho đồ của user, xử lý trang bị khung và kích hoạt vật phẩm. */
@Service
@Slf4j
public class InventoryService {

	private final UserRepository userRepository;
	private final UserItemRepository userItemRepository;
	private final BoosterActivationRepository activationRepository;
	private final ShopMapper mapper;
	private final ApplicationEventPublisher eventPublisher;
	private final EntityManager entityManager;
	private final TransactionTemplate transaction;
	private final MissionTracker missionTracker;
	private final StreakFreezeService streakFreezeService;

	public InventoryService(UserRepository userRepository, UserItemRepository userItemRepository,
			BoosterActivationRepository activationRepository, ShopMapper mapper,
			ApplicationEventPublisher eventPublisher, EntityManager entityManager,
			PlatformTransactionManager transactionManager, MissionTracker missionTracker,
			StreakFreezeService streakFreezeService) {
		this.missionTracker = missionTracker;
		this.streakFreezeService = streakFreezeService;
		this.userRepository = userRepository;
		this.userItemRepository = userItemRepository;
		this.activationRepository = activationRepository;
		this.mapper = mapper;
		this.eventPublisher = eventPublisher;
		this.entityManager = entityManager;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	/**
	 * Trả kho đồ đang sở hữu. Ẩn item có số lượng bằng 0, trừ booster đang hoạt động.
	 * Số lượt giữ streak hiển thị đã trừ phần dùng cho các ngày bỏ học chưa quyết toán.
	 */
	@Transactional(readOnly = true)
	public InventoryDTO getInventory(Long userId) {
		Instant now = Economy.now();
		BoosterActivation active = findActive(userId, now);
		Long activeItemId = active == null ? null : active.getShopItem().getId();
		List<UserItem> owned = userItemRepository.findAllByUserId(userId);
		Map<Long, Integer> freezeLeft = owned.stream().anyMatch(ui -> ui.getItemType() == ShopItemType.STREAK_FREEZE)
				? streakFreezeService.unitsLeft(userRepository.findById(userId).orElseThrow(), owned,
						StreakFreezeService.today())
				: Map.of();
		List<InventoryDTO.Item> items = owned.stream()
				.map(ui -> mapper.toInventoryItem(ui, freezeLeft.getOrDefault(ui.getItem().getId(), ui.getQuantity())))
				.filter(item -> item.quantity() > 0 || item.equipped() || item.itemId().equals(activeItemId))
				.toList();
		return new InventoryDTO(now, active == null ? null : ShopMapper.toActiveBooster(active), items);
	}

	/** Trả khung avatar và khung thẻ đang trang bị để app áp dụng khi đọc hồ sơ. */
	@Transactional(readOnly = true)
	public EquippedDTO getEquipped(Long userId) {
		String frameUrl = null;
		String cardFrameUrl = null;
		for (UserItem owned : userItemRepository.findAllByUserId(userId)) {
			if (!Boolean.TRUE.equals(owned.getEquipped())) {
				continue;
			}
			ItemConfig config = mapper.config(owned.getItem());
			if (owned.getItemType() == ShopItemType.AVATAR_FRAME) {
				frameUrl = config.frameUrl();
			} else if (owned.getItemType() == ShopItemType.CARD_FRAME) {
				cardFrameUrl = config.frameUrl();
			}
		}
		return new EquippedDTO(frameUrl, cardFrameUrl);
	}

	/** Tìm booster còn hiệu lực của user để hiển thị trong app. */
	@Transactional(readOnly = true)
	public InventoryDTO.ActiveBooster getActiveBooster(Long userId) {
		BoosterActivation active = findActive(userId, Economy.now());
		return active == null ? null : ShopMapper.toActiveBooster(active);
	}

	/** Trang bị item vào slot đã dùng chính item đó sẽ trả trạng thái hiện tại. */
	@Transactional
	public EquipmentDTO equip(Long userId, String slotName, Long itemId) {
		ShopItemType slot = parseSlot(slotName);
		if (itemId == null) {
			throw new ShopException(ShopErrorCode.VALIDATION_ERROR, "itemId is required");
		}
		Economy.lockUser(userRepository, userId);
		UserItem target = userItemRepository.findByUserIdAndItemId(userId, itemId).orElseThrow(() -> notOwned(itemId));
		if (target.getItemType() != slot) {
			throw new ShopException(ShopErrorCode.ITEM_NOT_EQUIPPABLE,
					"Item " + itemId + " is " + target.getItemType() + ", not " + slot);
		}
		if (!Boolean.TRUE.equals(target.getEquipped())) {
			// Bỏ item cũ và flush trước khi trang bị item mới để mỗi slot của user vẫn chỉ có một item.
			userItemRepository.findByUserIdAndItemTypeAndEquippedTrue(userId, slot).ifPresent(current -> {
				current.setEquipped(false);
				userItemRepository.saveAndFlush(current);
			});
			target.setEquipped(true);
			userItemRepository.saveAndFlush(target);
		}
		return new EquipmentDTO(slot, mapper.toInventoryItem(target));
	}

	/** Bỏ trang bị thành công cả khi slot đã trống. */
	@Transactional
	public EquipmentDTO unequip(Long userId, String slotName) {
		ShopItemType slot = parseSlot(slotName);
		Economy.lockUser(userRepository, userId);
		userItemRepository.findByUserIdAndItemTypeAndEquippedTrue(userId, slot).ifPresent(ui -> ui.setEquipped(false));
		return new EquipmentDTO(slot, null);
	}

	/**
	 * Kích hoạt một XP Booster. Bản ghi kích hoạt nhận diện lượt gửi lại bằng user_id và idempotency_key.
	 * Yêu cầu bị từ chối không mất item và không giữ khóa.
	 */
	public ActivationResultDTO activate(Long userId, Long itemId, String idempotencyKey) {
		String key = Economy.requireKey(idempotencyKey);
		ActivationResultDTO result;
		try {
			result = transaction.execute(status -> doActivate(userId, itemId, key));
		} catch (DataIntegrityViolationException e) {
			log.info("Activation {}:{} hit a constraint, re-evaluating: {}", userId, key,
					e.getMostSpecificCause().getMessage());
			entityManager.clear();
			result = transaction.execute(status -> doActivate(userId, itemId, key));
		}
		if (!result.replayed()) {
			eventPublisher.publishEvent(new ShopEvents.BoosterUsed(userId, itemId, result.activation().activationId()));
		}
		return result;
	}

	private ActivationResultDTO doActivate(Long userId, Long itemId, String key) {
		User user = Economy.lockUser(userRepository, userId);
		Instant now = Economy.now();
		BoosterActivation prior = activationRepository.findByUserIdAndIdempotencyKey(userId, key).orElse(null);
		if (prior != null) {
			if (!prior.getShopItem().getId().equals(itemId)) {
				throw new ShopException(ShopErrorCode.IDEMPOTENCY_KEY_REUSED,
						"Idempotency-Key was already used for another item");
			}
			int quantity = userItemRepository.findByUserIdAndItemId(userId, itemId).map(UserItem::getQuantity).orElse(0);
			return new ActivationResultDTO(ShopMapper.toActiveBooster(prior), quantity, now, true);
		}

		UserItem owned = userItemRepository.findByUserIdAndItemId(userId, itemId).orElseThrow(() -> notOwned(itemId));
		if (!owned.getItemType().isActivatable()) {
			throw new ShopException(ShopErrorCode.ITEM_NOT_ACTIVATABLE, "Item " + itemId + " cannot be activated");
		}
		if (owned.getQuantity() < 1) {
			throw new ShopException(ShopErrorCode.ITEM_QUANTITY_EMPTY, "No booster left for item " + itemId);
		}
		BoosterActivation active = findActive(userId, now);
		if (active != null) {
			throw new ShopException(ShopErrorCode.BOOSTER_ALREADY_ACTIVE, "An XP Booster is already active",
					Map.of("expiresAt", active.getExpiresAt()));
		}

		// Sau khi kiểm tra, chốt thời điểm và gán nhiệm vụ theo trạng thái trước khi dùng booster.
		Instant actionInstant = Economy.now();
		LocalDate missionDate = MissionTracker.missionDate(actionInstant);
		missionTracker.ensureAssigned(userId, missionDate, actionInstant);

		owned.setQuantity(owned.getQuantity() - 1);
		BoosterActivation activation = activationRepository.save(BoosterActivation.builder()
				.user(user)
				.shopItem(owned.getItem())
				.startedAt(actionInstant)
				.expiresAt(actionInstant.plus(Duration.ofMinutes(owned.getItem().boostDurationMinutesOrDefault())))
				.idempotencyKey(key)
				.build());
		userItemRepository.saveAndFlush(owned);
		missionTracker.apply(userId, missionDate, MissionTriggerEvent.BOOSTER_USED, "BOOSTER_USED:" + activation.getId(),
				MissionFacts.NONE, actionInstant);
		log.info("User {} activated booster item {} until {}", userId, itemId, activation.getExpiresAt());
		return new ActivationResultDTO(ShopMapper.toActiveBooster(activation), owned.getQuantity(), actionInstant, false);
	}

	private BoosterActivation findActive(Long userId, Instant now) {
		return activationRepository.findFirstByUserIdAndExpiresAtAfterOrderByExpiresAtDesc(userId, now).orElse(null);
	}

	private static ShopItemType parseSlot(String slot) {
		for (ShopItemType type : ShopItemType.values()) {
			if (type.isEquippable() && type.name().equals(slot)) {
				return type;
			}
		}
		throw new ShopException(ShopErrorCode.INVALID_EQUIPMENT_SLOT, "Unknown equipment slot: " + slot,
				Map.of("allowed", List.of(ShopItemType.AVATAR_FRAME, ShopItemType.CARD_FRAME)));
	}

	private static ShopException notOwned(Long itemId) {
		return new ShopException(ShopErrorCode.ITEM_NOT_OWNED, "Item " + itemId + " is not owned");
	}
}
