package vn.ptit.snapvocab.shop.domain.dto;

/** InventoryService kiểm tra itemId thiếu để trả đúng mã VALIDATION_ERROR của cửa hàng. */
public record EquipRequest(Long itemId) {
}
