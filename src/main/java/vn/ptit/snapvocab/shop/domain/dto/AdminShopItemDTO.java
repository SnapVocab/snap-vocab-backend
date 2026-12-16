package vn.ptit.snapvocab.shop.domain.dto;

import java.time.Instant;
import vn.ptit.snapvocab.shop.domain.enumeration.Behavior;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/**
 * Dữ liệu để admin chỉnh vật phẩm. Các trường theo loại nằm cùng cấp với trường chung.
 * Object key đi kèm URL xem trước. multiplier chỉ áp dụng XP_BOOSTER và do backend định nghĩa.
 */
public record AdminShopItemDTO(Long id, Long version, String code, ShopItemType type, Behavior behavior,
		String name, String description, String nameEn, String descriptionEn, String iconKey, String iconUrl,
		ShopItemStatus status,
		boolean purchasable, Long price, Instant availableFrom, Instant availableUntil, int sortOrder,
		String frameAssetKey, String frameAssetUrl, Integer boostDurationMinutes,
		Integer maxQuantity, Integer multiplier, Instant publishedAt, Instant createdAt, Instant updatedAt) {
}
