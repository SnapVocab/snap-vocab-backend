package vn.ptit.snapvocab.badge.domain.dto;

import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.badge.domain.enumeration.BadgeMetric;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/**
 * Kết quả đọc hoặc sync huy hiệu. coin và exp phản ánh số dư sau khi xử lý thưởng để app cập nhật tiêu đề.
 */
public record BadgesDTO(int earnedCount, int totalCount, int unseenCount, RewardTotals rewardTotals, long coin,
		long exp, List<Item> badges) {

	/** earnedAt và seen để trống khi chưa sở hữu. imageUrl để trống khi chưa có ảnh. */
	public record Item(Long id, String code, String name, String description, BadgeMetric metric, int threshold,
			long currentValue, String imageUrl, int sortOrder, boolean earned, Instant earnedAt, Boolean seen,
			Reward reward) {
	}

	/**
	 * Huy hiệu chưa mở dùng thưởng hiện tại trong danh mục. Huy hiệu đã mở dùng dữ liệu tại lúc trao.
	 * Trả null khi không có thưởng hoặc được mở trước khi tính năng thưởng tồn tại.
	 */
	public record Reward(int coin, int xp, RewardItem item) {
	}

	/** granted rỗng khi chưa mở, false nếu người học đã có sẵn vật phẩm thưởng. */
	public record RewardItem(String code, String name, ShopItemType type, String previewUrl, Boolean granted) {
	}

	/** Tổng coin và XP đã nhận, tính từ phần thưởng được ghi khi mở huy hiệu. */
	public record RewardTotals(long coin, long xp) {
	}
}
