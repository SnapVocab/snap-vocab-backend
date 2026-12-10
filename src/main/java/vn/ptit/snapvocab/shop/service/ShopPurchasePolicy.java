package vn.ptit.snapvocab.shop.service;

import java.time.Instant;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemDTO.BlockReason;

/**
 * Quy tắc mua dùng chung cho danh mục, thanh toán và điều kiện nhiệm vụ HAS_PURCHASABLE_ITEM.
 */
public final class ShopPurchasePolicy {

	private ShopPurchasePolicy() {
	}

	public static BlockReason blockReason(ShopItem item, int ownedQuantity, long coin) {
		if (!item.getType().isStackable() && ownedQuantity > 0) {
			return BlockReason.ALREADY_OWNED;
		}
		if (item.getType().isStackable() && ownedQuantity >= item.maxQuantityOrDefault()) {
			return BlockReason.MAX_QUANTITY_REACHED;
		}
		if (coin < item.getPrice()) {
			return BlockReason.INSUFFICIENT_COINS;
		}
		return null;
	}

	/** Kiểm tra vật phẩm còn bán ở thời điểm now và đủ điều kiện mua theo trạng thái của user. */
	public static boolean canBuyNow(ShopItem item, int ownedQuantity, long coin, Instant now) {
		return item.isAvailableAt(now) && blockReason(item, ownedQuantity, coin) == null;
	}
}
