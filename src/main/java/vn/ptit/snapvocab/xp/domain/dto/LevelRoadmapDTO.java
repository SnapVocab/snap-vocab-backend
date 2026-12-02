package vn.ptit.snapvocab.xp.domain.dto;

import java.util.List;

/** Every level with its XP threshold and reward; {@code currentLevel} is 0 when no level is configured. */
public record LevelRoadmapDTO(long totalXp, int currentLevel, List<Step> levels) {

	public record Step(int levelNumber, String title, long requiredExp, int rewardCoin, LevelRewardItemDTO rewardItem) {
	}
}
