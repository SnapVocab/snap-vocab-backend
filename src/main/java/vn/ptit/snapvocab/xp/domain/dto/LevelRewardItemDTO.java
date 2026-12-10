package vn.ptit.snapvocab.xp.domain.dto;

import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** Vật phẩm thưởng lên cấp. imageUrl dùng ảnh khung nếu là khung, còn lại dùng icon. */
public record LevelRewardItemDTO(String code, String name, ShopItemType type, String imageUrl) {
}
