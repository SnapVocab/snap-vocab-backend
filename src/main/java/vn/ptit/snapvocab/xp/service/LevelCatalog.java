package vn.ptit.snapvocab.xp.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import vn.ptit.snapvocab.user.domain.Level;

/**
 * Bộ 50 mốc mặc định. Từ cấp k − 1 lên k cần thêm 50 + 30 × (k − 2) XP.
 * Ví dụ tổng XP ở cấp 2, 10 và 50 lần lượt là 50, 1530 và 37730.
 * Mỗi lần lên cấp thưởng 20 + 5 × k coin. Một số mốc kèm vật phẩm Shop.
 */
public final class LevelCatalog {

	public static final int MAX_LEVEL = 50;

	/** Ánh xạ cấp mốc sang vật phẩm trong Shop và coin thay thế khi không nhận được item. */
	record ItemReward(String code, int fallbackCoin) {
	}

	static final Map<Integer, ItemReward> MILESTONE_ITEMS = Map.of(
			5, new ItemReward("STREAK_FREEZE", 100),
			10, new ItemReward("FRAME_BRONZE_LEARNER", 175),
			15, new ItemReward("XP_BOOSTER_X2_60M", 90),
			20, new ItemReward("FRAME_SILVER_SCHOLAR", 300),
			30, new ItemReward("FRAME_GOLDEN_WORDSMITH", 475),
			40, new ItemReward("FRAME_SPACE_DREAMER", 550),
			50, new ItemReward("FRAME_LEGENDARY", 750));

	private LevelCatalog() {
	}

	/** Tổng XP cần để đạt level. Cấp một bắt đầu ở 0 XP. */
	public static long requiredExp(int level) {
		long n = level - 1L;
		return 50 * n + 15 * n * (n - 1);
	}

	public static String title(int level) {
		if (level < 5) {
			return "Tân binh";
		}
		if (level < 10) {
			return "Người học chăm";
		}
		if (level < 15) {
			return "Thợ săn từ vựng";
		}
		if (level < 20) {
			return "Nhà thám hiểm";
		}
		if (level < 30) {
			return "Bậc thầy từ vựng";
		}
		if (level < 40) {
			return "Hiền triết";
		}
		return "Huyền thoại";
	}

	/** Cấp một là điểm bắt đầu nên không trả thưởng. */
	public static int rewardCoin(int level) {
		return level <= 1 ? 0 : 20 + 5 * level;
	}

	public static List<Level> defaults() {
		List<Level> levels = new ArrayList<>(MAX_LEVEL);
		for (int n = 1; n <= MAX_LEVEL; n++) {
			Level level = new Level();
			level.setLevelNumber(n);
			level.setRequiredExp(requiredExp(n));
			level.setTitle(title(n));
			level.setRewardCoin(rewardCoin(n));
			ItemReward item = MILESTONE_ITEMS.get(n);
			level.setRewardItemCode(item == null ? null : item.code());
			level.setRewardItemFallbackCoin(item == null ? 0 : item.fallbackCoin());
			levels.add(level);
		}
		return levels;
	}
}
