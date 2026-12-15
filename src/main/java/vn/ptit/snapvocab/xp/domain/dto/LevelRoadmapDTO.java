package vn.ptit.snapvocab.xp.domain.dto;

import java.util.List;

/** Danh sách mốc XP và phần thưởng. currentLevel bằng 0 nếu chưa cấu hình cấp. */
public record LevelRoadmapDTO(long totalXp, int currentLevel, List<Step> levels) {

	public record Step(int levelNumber, String title, long requiredExp, int rewardCoin, LevelRewardItemDTO rewardItem) {
	}
}
