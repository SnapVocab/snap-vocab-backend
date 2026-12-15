package vn.ptit.snapvocab.xp.domain.dto;

import java.time.Instant;

/**
 * Mốc vừa đạt và phần thưởng đã nhận. itemGranted bằng 0 nếu đã đổi sang coin, ví dụ khi đã sở hữu khung.
 */
public record LevelUpDTO(long id, int levelNumber, String title, int rewardCoin, LevelRewardItemDTO rewardItem,
		int itemGranted, long fallbackCoin, Instant reachedAt) {
}
