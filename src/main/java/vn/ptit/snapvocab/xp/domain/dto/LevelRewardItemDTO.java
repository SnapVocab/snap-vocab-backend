package vn.ptit.snapvocab.xp.domain.dto;

import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** A Shop item paid for reaching a level. {@code imageUrl}: the frame for a frame, otherwise the item's icon. */
public record LevelRewardItemDTO(String code, String name, ShopItemType type, String imageUrl) {
}
