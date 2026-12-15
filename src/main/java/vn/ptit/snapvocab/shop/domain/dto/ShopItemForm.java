package vn.ptit.snapvocab.shop.domain.dto;

import java.time.Instant;

/**
 * Trường admin có thể đưa vào body tạo hoặc sửa vật phẩm. PATCH gửi trường cần đổi và version.
 * type là chuỗi để service báo lỗi nghiệp vụ khi loại không hợp lệ. Body không được sửa trường do server quản lý.
 */
public record ShopItemForm(String code, String type, String name, String description, String nameEn,
		String descriptionEn, String iconKey,
		Boolean purchasable, Long price, Instant availableFrom, Instant availableUntil, Integer sortOrder,
		String frameAssetKey, Integer boostDurationMinutes, Integer maxQuantity) {
}
