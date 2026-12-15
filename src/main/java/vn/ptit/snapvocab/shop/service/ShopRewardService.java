package vn.ptit.snapvocab.shop.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.UserItem;
import vn.ptit.snapvocab.shop.domain.enumeration.CoinSourceType;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.progress.service.StreakFreezeService;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.repository.UserItemRepository;

/** Giao item thưởng vào kho hoặc quy đổi thành coin theo điều kiện của phần thưởng. */
@Service
@RequiredArgsConstructor
public class ShopRewardService {

	private final UserRepository userRepository;
	private final ShopItemRepository shopItemRepository;
	private final UserItemRepository userItemRepository;
	private final WalletService walletService;
	private final StreakFreezeService streakFreezeService;

	public record RewardGrant(int grantedQuantity, long fallbackCoin) {
	}

	/**
	 * Trao item thưởng theo mã cố định. Nếu user đã sở hữu, đạt giới hạn hoặc item không còn đủ điều kiện, quy đổi từng đơn vị sang coin.
	 * Dòng quy đổi dùng khóa {@code eventKey}:FALLBACK. Lỗi kỹ thuật làm rollback thay vì quy đổi.
	 * Chạy trong transaction nhận thưởng. Biên nhận và khóa duy nhất của sổ coin ngăn nhận lặp.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public RewardGrant grantShopItemReward(Long userId, String itemCode, int quantity, long fallbackCoin,
			CoinSourceType source, String eventKey) {
		if (quantity < 1 || fallbackCoin < 0 || source == null || source == CoinSourceType.SHOP_PURCHASE) {
			throw new IllegalArgumentException("quantity >= 1, fallbackCoin >= 0 and a reward source are required");
		}
		User user = Economy.lockUser(userRepository, userId);
		ShopItem item = shopItemRepository.findByCode(itemCode)
				.orElseThrow(() -> new ShopException(ShopErrorCode.SHOP_ITEM_NOT_FOUND, "Reward item " + itemCode + " not found"));
		if (item.getType() == ShopItemType.STREAK_FREEZE) {
			// Tính và trừ lượt giữ streak đã dùng trước khi thêm lượt mới, giống luồng mua.
			streakFreezeService.settle(user, StreakFreezeService.today());
		}
		UserItem owned = userItemRepository.findByUserIdAndItemId(userId, item.getId()).orElse(null);
		int current = owned == null ? 0 : owned.getQuantity();

		int grantable;
		if (item.getStatus() == ShopItemStatus.DRAFT) {
			grantable = 0;
		} else if (!item.getType().isStackable()) {
			grantable = owned == null ? 1 : 0;
		} else {
			grantable = Math.max(0, Math.min(quantity, item.maxQuantityOrDefault() - current));
		}

		if (grantable > 0) {
			if (owned == null) {
				owned = UserItem.builder().user(user).item(item).itemType(item.getType()).quantity(grantable).build();
			} else {
				owned.setQuantity(current + grantable);
			}
			userItemRepository.saveAndFlush(owned);
		}
		long coin = (long) (quantity - grantable) * fallbackCoin;
		if (coin > 0) {
			walletService.apply(user, coin, source, item.getCode(), item.getName(), item.getNameEn(),
					eventKey + ":FALLBACK");
		}
		return new RewardGrant(grantable, coin);
	}
}
