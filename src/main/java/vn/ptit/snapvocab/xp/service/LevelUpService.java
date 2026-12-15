package vn.ptit.snapvocab.xp.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.common.util.LocalizedText;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;
import vn.ptit.snapvocab.notification.repository.NotificationRepository;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.enumeration.CoinSourceType;
import vn.ptit.snapvocab.shop.repository.CoinTransactionRepository;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.shop.service.ShopMapper;
import vn.ptit.snapvocab.shop.service.ShopRewardService;
import vn.ptit.snapvocab.shop.service.WalletService;
import vn.ptit.snapvocab.user.domain.Level;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.LevelRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.domain.UserLevelUp;
import vn.ptit.snapvocab.xp.domain.dto.LevelRewardItemDTO;
import vn.ptit.snapvocab.xp.domain.dto.LevelRoadmapDTO;
import vn.ptit.snapvocab.xp.domain.dto.LevelUpDTO;
import vn.ptit.snapvocab.xp.domain.dto.SeenLevelUpsResultDTO;
import vn.ptit.snapvocab.xp.repository.UserLevelUpRepository;

/**
 * Pays a level's reward the first time a learner's XP reaches it. Only levels crossed by an award are paid: a learner
 * who already had the XP when levels were introduced holds those levels without rewards or popups (no backfill).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LevelUpService {

	public static final String ROUTE = "/level-progress";
	static final int MAX_SEEN_IDS = 50;
	private static final Duration THRESHOLD_CACHE_TTL = Duration.ofMinutes(5);

	private final LevelRepository levelRepository;
	private final UserLevelUpRepository userLevelUpRepository;
	private final UserRepository userRepository;
	private final CoinTransactionRepository coinTransactionRepository;
	private final ShopItemRepository shopItemRepository;
	private final WalletService walletService;
	private final ShopRewardService shopRewardService;
	private final ShopMapper shopMapper;
	private final NotificationRepository notificationRepository;
	private final UserNotificationRepository userNotificationRepository;

	/** Sorted level thresholds, so an award that crosses no level costs no query (most awards are a few XP). */
	private record Thresholds(long[] values, Instant loadedAt) {
	}

	private volatile Thresholds thresholds;

	/**
	 * Called by {@link XpService#award} after it raised {@code users.exp} from {@code before} to {@code after}, inside
	 * its transaction and holding the user row lock, so the reward and the XP commit or roll back together.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void onExpGained(User lockedUser, long before, long after) {
		if (after <= before || !crossesAnyThreshold(before, after)) {
			return;
		}
		List<Level> reached = levelRepository
				.findByRequiredExpGreaterThanAndRequiredExpLessThanEqualOrderByLevelNumberAsc(before, after);
		UserLevelUp highest = null;
		for (Level level : reached) {
			if (!userLevelUpRepository.existsByUserIdAndLevelNumber(lockedUser.getId(), level.getLevelNumber())) {
				highest = userLevelUpRepository.save(rewarded(lockedUser, level));
			}
		}
		if (highest != null) {
			notify(lockedUser, highest);
		}
	}

	boolean crossesAnyThreshold(long before, long after) {
		Thresholds cached = thresholds;
		if (cached == null || cached.loadedAt().plus(THRESHOLD_CACHE_TTL).isBefore(Instant.now())) {
			cached = new Thresholds(levelRepository.findAllByOrderByLevelNumberAsc().stream()
					.mapToLong(Level::getRequiredExp).sorted().toArray(), Instant.now());
			thresholds = cached;
		}
		return Arrays.stream(cached.values()).anyMatch(t -> t > before && t <= after);
	}

	/**
	 * One event key per learner and level; the ledgers' UNIQUE event_key backs up UNIQUE(user_id, level_number). A
	 * reward item missing from the Shop is skipped rather than failing the XP award that crossed the level.
	 */
	private UserLevelUp rewarded(User user, Level level) {
		String eventKey = "LEVEL_REWARD:" + user.getId() + ":" + level.getLevelNumber();
		int coin = level.getRewardCoin() == null ? 0 : level.getRewardCoin();
		if (coin > 0 && coinTransactionRepository.findByEventKey(eventKey).isEmpty()) {
			walletService.apply(user, coin, CoinSourceType.LEVEL_REWARD, "LEVEL_" + level.getLevelNumber(),
					"Lên cấp " + level.getLevelNumber(), "Level " + level.getLevelNumber() + " reward", eventKey);
		}
		String itemCode = level.getRewardItemCode();
		int granted = 0;
		long fallback = 0;
		if (itemCode != null && shopItemRepository.findByCode(itemCode).isPresent()) {
			int fallbackCoin = level.getRewardItemFallbackCoin() == null ? 0 : level.getRewardItemFallbackCoin();
			ShopRewardService.RewardGrant grant = shopRewardService.grantShopItemReward(user.getId(), itemCode, 1,
					fallbackCoin, CoinSourceType.LEVEL_REWARD, eventKey + ":ITEM");
			granted = grant.grantedQuantity();
			fallback = grant.fallbackCoin();
		} else if (itemCode != null) {
			log.warn("Level {} reward item {} is not in the Shop; skipped", level.getLevelNumber(), itemCode);
			itemCode = null;
		}
		return UserLevelUp.builder()
				.user(user)
				.levelNumber(level.getLevelNumber())
				.title(level.getTitle())
				.titleEn(level.getTitleEn())
				.rewardCoin(coin)
				.rewardItemCode(itemCode)
				.rewardItemGranted(granted)
				.rewardFallbackCoin(fallback)
				.build();
	}

	/** One inbox message per award, for the highest level it reached; opens the level screen. In-app only. */
	private void notify(User user, UserLevelUp levelUp) {
		String dedupeKey = "LEVEL_UP:" + user.getId() + ":" + levelUp.getLevelNumber();
		if (notificationRepository.existsByDedupeKey(dedupeKey)) {
			return;
		}
		String title = levelUp.getTitle() == null || levelUp.getTitle().isBlank()
				? "Bạn đã lên cấp " + levelUp.getLevelNumber() + "!"
				: "Bạn đã lên cấp " + levelUp.getLevelNumber() + " · " + levelUp.getTitle() + "!";
		Notification notification = notificationRepository.saveAndFlush(Notification.builder()
				.type(NotificationType.LEVEL_UP)
				.title(title)
				.content("Phần thưởng lên cấp đã được thêm vào ví và kho đồ của bạn. Nhấn để xem lộ trình cấp độ.")
				.route(ROUTE)
				.dedupeKey(dedupeKey)
				.build());
		userNotificationRepository.save(UserNotification.builder().user(user).notification(notification).build());
	}

	@Transactional(readOnly = true)
	public LevelRoadmapDTO roadmap(Long userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
		long exp = user.getExp();
		List<Level> levels = levelRepository.findAllByOrderByLevelNumberAsc();
		Map<String, ShopItem> items = items(levels.stream().map(Level::getRewardItemCode).toList());
		int current = levels.stream().filter(l -> l.getRequiredExp() <= exp)
				.mapToInt(Level::getLevelNumber).max().orElse(0);
		return new LevelRoadmapDTO(exp, current, levels.stream()
				.map(l -> new LevelRoadmapDTO.Step(l.getLevelNumber(), LocalizedText.pick(l.getTitle(), l.getTitleEn()),
						l.getRequiredExp(),
						l.getRewardCoin() == null ? 0 : l.getRewardCoin(), item(items, l.getRewardItemCode())))
				.toList());
	}

	/** Level-ups the app has not celebrated yet, lowest first. */
	@Transactional(readOnly = true)
	public List<LevelUpDTO> pending(Long userId) {
		List<UserLevelUp> unseen = userLevelUpRepository.findByUserIdAndSeenAtIsNullOrderByLevelNumberAsc(userId);
		Map<String, ShopItem> items = items(unseen.stream().map(UserLevelUp::getRewardItemCode).toList());
		return unseen.stream()
				.map(u -> new LevelUpDTO(u.getId(), u.getLevelNumber(), LocalizedText.pick(u.getTitle(), u.getTitleEn()),
						u.getRewardCoin(),
						item(items, u.getRewardItemCode()), u.getRewardItemGranted(), u.getRewardFallbackCoin(),
						u.getCreatedAt()))
				.toList();
	}

	/** Idempotent; ids that are not the learner's unseen level-ups are ignored. */
	@Transactional
	public SeenLevelUpsResultDTO markSeen(Long userId, List<Long> ids) {
		if (ids == null || ids.isEmpty() || ids.size() > MAX_SEEN_IDS
				|| ids.stream().anyMatch(id -> id == null || id <= 0)) {
			throw new BadRequestAlertException("VALIDATION_ERROR");
		}
		userLevelUpRepository.markSeen(userId, new HashSet<>(ids), Economy.now());
		return new SeenLevelUpsResultDTO(userLevelUpRepository.countByUserIdAndSeenAtIsNull(userId));
	}

	private Map<String, ShopItem> items(List<String> codes) {
		Set<String> wanted = codes.stream().filter(Objects::nonNull).collect(Collectors.toSet());
		return wanted.isEmpty() ? Map.of()
				: shopItemRepository.findByCodeIn(wanted).stream()
						.collect(Collectors.toMap(ShopItem::getCode, Function.identity()));
	}

	/** Null-safe: most levels have no item, and {@code Map.of().get(null)} throws. */
	private LevelRewardItemDTO item(Map<String, ShopItem> items, String code) {
		return code == null ? null : item(items.get(code));
	}

	private LevelRewardItemDTO item(ShopItem item) {
		if (item == null) {
			return null;
		}
		String frame = shopMapper.config(item).frameUrl();
		return new LevelRewardItemDTO(item.getCode(), LocalizedText.pick(item.getName(), item.getNameEn()), item.getType(),
				frame != null ? frame : shopMapper.iconUrl(item));
	}
}
