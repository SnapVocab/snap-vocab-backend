package vn.ptit.snapvocab.xp.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import vn.ptit.snapvocab.user.domain.Level;

/**
 * The default 50-level curve ("Vừa"): going from level k-1 to k costs 50 + 30·(k-2) XP, so level 2 needs 50 XP,
 * level 10 needs 1,530 and level 50 needs 37,730. Every level-up pays 20 + 5·k Coin; milestone levels add a Shop item.
 * migration_levels_v1.sql inserts the same rows.
 */
public final class LevelCatalog {

	public static final int MAX_LEVEL = 50;

	/** Milestone level → Shop item code and the Coin paid instead (half its Shop price) when it cannot be granted. */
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

	/** Total XP needed to reach {@code level} (level 1 = 0). */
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

	/** Level 1 is where everyone starts, so it pays nothing. */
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
