package vn.ptit.snapvocab.progress.domain.dto;

import java.time.LocalDate;

/** freezeCount là số lượt giữ streak còn sở hữu. lastFrozenDate là ngày gần nhất đã dùng một lượt. */
public record StreakDTO(int currentStreak, int longestStreak, LocalDate lastStudiedDate, int freezeCount,
		LocalDate lastFrozenDate) {
}
