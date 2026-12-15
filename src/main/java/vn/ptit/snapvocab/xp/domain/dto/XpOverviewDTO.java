package vn.ptit.snapvocab.xp.domain.dto;

import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.xp.domain.XpSourceType;

/** Thông tin XP, cấp hiện tại và hoạt động XP gần đây để hiển thị trong app. */
public record XpOverviewDTO(long totalXp, LevelInfo level, List<XpEvent> recentEvents) {

	/** Ở cấp tối đa, nextLevelXp rỗng và progress bằng 1. */
	public record LevelInfo(int levelNumber, String title, long minXp, Long nextLevelXp, double progress) {
	}

	public record XpEvent(XpSourceType sourceType, int amount, Instant createdAt) {
	}
}
