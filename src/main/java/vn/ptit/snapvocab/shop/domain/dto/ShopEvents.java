package vn.ptit.snapvocab.shop.domain.dto;

import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** Các sự kiện phát sau khi transaction commit. Request gửi lại không phát sự kiện lần nữa. */
public final class ShopEvents {

	private ShopEvents() {
	}

	public record ShopItemPurchased(Long userId, Long itemId, ShopItemType type, Long transactionId) {
	}

	public record BoosterUsed(Long userId, Long itemId, Long activationId) {
	}
}
