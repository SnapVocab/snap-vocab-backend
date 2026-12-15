package vn.ptit.snapvocab.badge.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import vn.ptit.snapvocab.badge.domain.Badge;
import vn.ptit.snapvocab.badge.domain.enumeration.BadgeMetric;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/**
 * Dữ liệu danh mục để admin xem và sửa. Khi PATCH, gửi lại version đã đọc cùng các trường thay đổi.
 * rewardItem mô tả vật phẩm thưởng để màn hình có thể hiển thị ngay.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record AdminBadgeDTO(Long id, String code, String name, String description, String nameEn,
		String descriptionEn, BadgeMetric metric,
		Integer threshold, String imageKey, String imageUrl, Integer sortOrder,
		@JsonProperty("isActive") Boolean isActive, Integer rewardCoin, Integer rewardXp, String rewardItemCode,
		RewardItem rewardItem, Long version, Long earnerCount, Instant createdAt, Instant updatedAt) {

	public record RewardItem(String name, ShopItemType type, ShopItemStatus status, Boolean purchasable,
			String previewUrl) {
	}

	public static AdminBadgeDTO of(Badge badge, String imageUrl, long earnerCount, RewardItem rewardItem) {
		return new AdminBadgeDTO(badge.getId(), badge.getCode(), badge.getName(), badge.getDescription(),
				badge.getNameEn(), badge.getDescriptionEn(),
				badge.getMetric(), badge.getThreshold(), badge.getImageKey(), imageUrl, badge.getSortOrder(),
				badge.getActive(),
				badge.getRewardCoin(), badge.getRewardXp(), badge.getRewardItemCode(), rewardItem,
				badge.getVersion(), earnerCount, badge.getCreatedAt(), badge.getUpdatedAt());
	}
}
