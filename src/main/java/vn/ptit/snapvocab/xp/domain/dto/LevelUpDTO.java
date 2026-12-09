package vn.ptit.snapvocab.xp.domain.dto;

import java.time.Instant;

/**
 * A level reached and what it paid. {@code itemGranted} is 0 when the item became {@code fallbackCoin} instead
 * (a frame already owned, a booster at its cap).
 */
public record LevelUpDTO(long id, int levelNumber, String title, int rewardCoin, LevelRewardItemDTO rewardItem,
		int itemGranted, long fallbackCoin, Instant reachedAt) {
}
