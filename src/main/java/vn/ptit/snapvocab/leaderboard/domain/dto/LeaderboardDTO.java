package vn.ptit.snapvocab.leaderboard.domain.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Kết quả bảng xếp hạng dành cho người học, gồm hạng, điểm và thông tin hiển thị công khai. */
public record LeaderboardDTO(LocalDate weekStart, LocalDate weekEnd, String timezone, Instant endsAt,
		@JsonProperty("isFinal") boolean isFinal, Instant asOf, int participants, List<Row> entries, Me me) {

	/** level tính theo tổng XP của user. Trả null nếu chưa có cấu hình cấp. */
	public record Row(int rank, String displayName, String avatarUrl, String avatarFrameUrl, long score,
			Integer rankChange, @JsonProperty("isMe") boolean isMe, Integer level) {
	}

	public record Me(boolean eligible, Integer rank, long score, Integer rankChange, Long xpToNextRank,
			Integer nextRank) {
	}
}
