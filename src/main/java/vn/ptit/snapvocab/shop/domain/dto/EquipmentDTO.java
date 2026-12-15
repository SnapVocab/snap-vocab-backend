package vn.ptit.snapvocab.shop.domain.dto;

import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** Trạng thái slot sau khi trang bị hoặc gỡ. item rỗng nghĩa là app dùng mặc định. */
public record EquipmentDTO(ShopItemType slot, InventoryDTO.Item item) {
}
