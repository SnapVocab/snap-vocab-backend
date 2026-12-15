package vn.ptit.snapvocab.leaderboard.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import vn.ptit.snapvocab.xp.domain.XpSourceType;

/** Toàn bộ bảng của một snapshot, kèm tín hiệu XP để admin kiểm tra. */
public record AdminLeaderboardDTO(LocalDate weekStart, LocalDate weekEnd, String timezone, Instant endsAt,
		@JsonProperty("isFinal") boolean isFinal, Instant asOf, List<XpSourceType> countedSources,
		long eligibleLearners, int participants, long totalXp, List<Row> entries) {

	public record Row(int rank, boolean tied, long userId, String displayName, String email, long score,
			Instant reachedAt, long reviewXp, long quizXp, long bonusXp, int events, int activeDays,
			int reviewDays, long peakHourXp, Integer rankChange) {
	}
}
