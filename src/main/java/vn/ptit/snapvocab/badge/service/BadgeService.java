package vn.ptit.snapvocab.badge.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.common.util.LocalizedText;
import vn.ptit.snapvocab.badge.domain.Badge;
import vn.ptit.snapvocab.badge.domain.UserBadge;
import vn.ptit.snapvocab.badge.domain.UserBadgeWordCredit;
import vn.ptit.snapvocab.badge.domain.dto.BadgesDTO;
import vn.ptit.snapvocab.badge.domain.dto.SeenBadgesResultDTO;
import vn.ptit.snapvocab.badge.domain.enumeration.BadgeMetric;
import vn.ptit.snapvocab.badge.repository.BadgeRepository;
import vn.ptit.snapvocab.badge.repository.UserBadgeRepository;
import vn.ptit.snapvocab.badge.repository.UserBadgeWordCreditRepository;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.pronunciation.repository.UserPronunciationAttemptRepository;
import vn.ptit.snapvocab.quiz.repository.QuizRepository;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.enumeration.CoinSourceType;
import vn.ptit.snapvocab.shop.repository.CoinTransactionRepository;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.shop.service.ShopMapper;
import vn.ptit.snapvocab.shop.service.ShopRewardService;
import vn.ptit.snapvocab.shop.service.WalletService;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.domain.XpSourceType;
import vn.ptit.snapvocab.xp.service.XpService;

/**
 * Hành động học ghi nhận từ qua {@link #recordWordCredit}. {@link #sync} mới đối chiếu điều kiện và mở huy hiệu.
 * Phần thưởng được ghi cùng transaction và lưu thông tin đã trả trên {@code user_badges}. Nếu lỗi, lần sync sau sẽ thử lại.
 * Huy hiệu đã mở được giữ lại và luồng này không phát thông báo.
 */
@Service
@RequiredArgsConstructor
public class BadgeService {

	static final int MAX_SEEN_IDS = 50;

	private final UserRepository userRepository;
	private final QuizRepository quizRepository;
	private final UserPronunciationAttemptRepository pronunciationAttemptRepository;
	private final BadgeRepository badgeRepository;
	private final UserBadgeRepository userBadgeRepository;
	private final UserBadgeWordCreditRepository wordCreditRepository;
	private final WalletService walletService;
	private final XpService xpService;
	private final ShopRewardService shopRewardService;
	private final ShopItemRepository shopItemRepository;
	private final CoinTransactionRepository coinTransactionRepository;
	private final ShopMapper shopMapper;

	/** API chỉ đọc. Huy hiệu đủ điều kiện vẫn có {@code earned = false} cho đến khi sync. */
	@Transactional(readOnly = true)
	public BadgesDTO getBadges(Long userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
		return view(user, metrics(user), userBadgeRepository.findByUserId(userId));
	}

	/**
	 * Mở các huy hiệu đang bật, đã đạt ngưỡng và user chưa sở hữu.
	 * Khóa user để chạy tuần tự với hoàn thành quiz, thêm thẻ và các lượt sync khác. READ_COMMITTED đọc được lượt vừa commit.
	 * Ràng buộc duy nhất của cặp user và badge bảo vệ DB khi xử lý đồng thời.
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public BadgesDTO sync(Long userId) {
		User user = Economy.lockUser(userRepository, userId);
		Map<BadgeMetric, Long> values = metrics(user);
		List<UserBadge> earned = new ArrayList<>(userBadgeRepository.findByUserId(userId));
		List<Long> earnedIds = earned.stream().map(ub -> ub.getBadge().getId()).toList();
		for (Badge badge : badgeRepository.findAllByOrderBySortOrderAscIdAsc()) {
			if (badge.getActive() && !earnedIds.contains(badge.getId())
					&& values.get(badge.getMetric()) >= badge.getThreshold()) {
				earned.add(userBadgeRepository.save(rewarded(user, badge)));
			}
		}
		return view(user, values, earned);
	}

	/**
	 * Trao phần thưởng hiện tại và lưu lại cấu hình đã trao. Dùng khóa sự kiện theo user và badge để chống trả hai lần.
	 * XP huy hiệu không dùng booster. Item thưởng là khung không bán và không quy đổi coin.
	 * Nếu sổ giao dịch đã có thưởng, tạo lại bản ghi mở huy hiệu mà không trả thưởng lần nữa.
	 */
	private UserBadge rewarded(User user, Badge badge) {
		String eventKey = "BADGE_REWARD:" + user.getId() + ":" + badge.getId();
		if (badge.getRewardCoin() > 0 && coinTransactionRepository.findByEventKey(eventKey).isEmpty()) {
			walletService.apply(user, badge.getRewardCoin(), CoinSourceType.BADGE_REWARD, badge.getCode(),
					badge.getName(), badge.getNameEn(), eventKey);
		}
		if (badge.getRewardXp() > 0) {
			xpService.award(user.getId(), XpSourceType.BADGE_REWARD, badge.getRewardXp(), eventKey);
		}
		Boolean itemGranted = badge.getRewardItemCode() == null ? null
				: shopRewardService.grantShopItemReward(user.getId(), badge.getRewardItemCode(), 1, 0,
						CoinSourceType.BADGE_REWARD, eventKey + ":ITEM").grantedQuantity() == 1;
		return UserBadge.builder()
				.user(user)
				.badge(badge)
				.rewardCoin(badge.getRewardCoin())
				.rewardXp(badge.getRewardXp())
				.rewardItemCode(badge.getRewardItemCode())
				.rewardItemGranted(itemGranted)
				.build();
	}

	/** Chỉ đánh dấu đã xem cho huy hiệu thuộc user và chưa xem. ID khác được bỏ qua. */
	@Transactional
	public SeenBadgesResultDTO markSeen(Long userId, List<Long> badgeIds) {
		if (badgeIds == null || badgeIds.isEmpty() || badgeIds.size() > MAX_SEEN_IDS
				|| badgeIds.stream().anyMatch(id -> id == null || id <= 0)) {
			throw new BadRequestAlertException("VALIDATION_ERROR");
		}
		userBadgeRepository.markSeen(userId, badgeIds, Economy.now());
		return new SeenBadgesResultDTO(userBadgeRepository.countByUserIdAndSeenAtIsNull(userId));
	}

	/**
	 * Khi người học thêm thẻ có dữ liệu dùng được cho quiz vào bộ riêng, ghi nhận mỗi từ đã chuẩn hóa một lần mỗi tài khoản.
	 * Chạy trong cùng transaction sau khi user đã được khóa. Lần sync sau mới trao huy hiệu.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordWordCredit(Long userId, byte[] wordHash, Instant actionInstant) {
		if (!wordCreditRepository.existsByUserIdAndWordHash(userId, wordHash)) {
			wordCreditRepository.save(UserBadgeWordCredit.builder()
					.user(userRepository.getReferenceById(userId))
					.wordHash(wordHash)
					.createdAt(actionInstant)
					.build());
		}
	}

	private Map<BadgeMetric, Long> metrics(User user) {
		Map<BadgeMetric, Long> values = new EnumMap<>(BadgeMetric.class);
		values.put(BadgeMetric.LONGEST_STREAK_DAYS, (long) user.getLongestStreakDays());
		values.put(BadgeMetric.QUIZ_COMPLETED, quizRepository.countCompleted(user.getId()));
		values.put(BadgeMetric.PERFECT_QUIZ, quizRepository.countPerfect(user.getId()));
		values.put(BadgeMetric.DISTINCT_WORDS_ADDED, wordCreditRepository.countByUserId(user.getId()));
		values.put(BadgeMetric.PRONUNCIATION_PRACTICED, pronunciationAttemptRepository.countPassedByUserId(user.getId()));
		return values;
	}

	/** Hiển thị huy hiệu đang bật và huy hiệu đã mở dù admin đã tắt, theo thứ tự danh mục. */
	private BadgesDTO view(User user, Map<BadgeMetric, Long> values, List<UserBadge> earned) {
		Map<Long, UserBadge> byBadgeId = earned.stream()
				.collect(Collectors.toMap(ub -> ub.getBadge().getId(), Function.identity()));
		List<Badge> shown = badgeRepository.findAllByOrderBySortOrderAscIdAsc().stream()
				.filter(b -> b.getActive() || byBadgeId.containsKey(b.getId()))
				.toList();
		// Tra item thưởng theo lô, mỗi huy hiệu có tối đa một item.
		List<String> codes = Stream.concat(shown.stream().map(Badge::getRewardItemCode),
				earned.stream().map(UserBadge::getRewardItemCode)).filter(Objects::nonNull).distinct().toList();
		Map<String, ShopItem> rewardItems = codes.isEmpty() ? Map.of()
				: shopItemRepository.findByCodeIn(codes).stream()
						.collect(Collectors.toMap(ShopItem::getCode, Function.identity()));
		List<BadgesDTO.Item> items = shown.stream()
				.map(b -> item(b, values.get(b.getMetric()), byBadgeId.get(b.getId()), rewardItems))
				.toList();
		int earnedCount = (int) items.stream().filter(BadgesDTO.Item::earned).count();
		int unseenCount = (int) items.stream().filter(i -> Boolean.FALSE.equals(i.seen())).count();
		BadgesDTO.RewardTotals totals = new BadgesDTO.RewardTotals(
				earned.stream().mapToLong(ub -> ub.getRewardCoin() == null ? 0 : ub.getRewardCoin()).sum(),
				earned.stream().mapToLong(ub -> ub.getRewardXp() == null ? 0 : ub.getRewardXp()).sum());
		return new BadgesDTO(earnedCount, items.size(), unseenCount, totals, user.getCoin(), user.getExp(), items);
	}

	private BadgesDTO.Item item(Badge b, long currentValue, UserBadge earned, Map<String, ShopItem> rewardItems) {
		return new BadgesDTO.Item(b.getId(), b.getCode(), LocalizedText.pick(b.getName(), b.getNameEn()),
				LocalizedText.pick(b.getDescription(), b.getDescriptionEn()), b.getMetric(),
				b.getThreshold(), currentValue, shopMapper.url(b.getImageKey()), b.getSortOrder(), earned != null,
				earned == null ? null : earned.getCreatedAt(), earned == null ? null : earned.getSeenAt() != null,
				earned == null ? reward(b.getRewardCoin(), b.getRewardXp(), b.getRewardItemCode(), null, rewardItems)
						: earned.getRewardCoin() == null ? null
								: reward(earned.getRewardCoin(), earned.getRewardXp(), earned.getRewardItemCode(),
										earned.getRewardItemGranted(), rewardItems));
	}

	private BadgesDTO.Reward reward(int coin, int xp, String itemCode, Boolean granted,
			Map<String, ShopItem> rewardItems) {
		ShopItem item = itemCode == null ? null : rewardItems.get(itemCode);
		if (coin == 0 && xp == 0 && item == null) {
			return null;
		}
		return new BadgesDTO.Reward(coin, xp, item == null ? null
				: new BadgesDTO.RewardItem(item.getCode(), LocalizedText.pick(item.getName(), item.getNameEn()), item.getType(),
						shopMapper.config(item).frameUrl(), granted));
	}
}
