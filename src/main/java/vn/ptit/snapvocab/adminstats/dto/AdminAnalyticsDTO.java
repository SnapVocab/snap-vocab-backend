package vn.ptit.snapvocab.adminstats.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.CoinDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ErrorCount;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ScanConfig;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ScanDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.Thresholds;

/**
 * Payload Analytics cho trang admin. internalExcluded đếm tài khoản nội bộ ngoài nhóm admin đã bị loại.
 */
public record AdminAnalyticsDTO(Instant generatedAt, int days, Learning learning, Retention retention, Economy economy,
		Scan scan, Previous previous, long internalExcluded, Thresholds thresholds) {

	/** Chỉ số của kỳ trước có cùng độ dài để hiển thị xu hướng tăng hoặc giảm. */
	public record Previous(long learners, long reviews, long newWords, long quizAnswers, long coinIn, long coinOut,
			long scans) {}

	/**
	 * learners là số người có hoạt động học trong kỳ. quizLearners là số người có câu trả lời trong quiz đã hoàn thành.
	 */
	public record Learning(Cards cards, List<LearningDay> daily, long learners, Ratings ratings,
			RecallByLearner recallByLearner, QuizSessions quizSessions, long quizLearners, List<TopicStat> topics,
			List<HardWord> hardWords) {}

	/**
	 * Tính tỷ lệ nhớ riêng của mỗi user rồi lấy trung bình. Khoảng tin cậy 95% lấy mẫu lại theo người học.
	 * Nếu không có ai đã chấm từ lần ôn thứ hai, trả null.
	 */
	public record RecallByLearner(long learners, Double mean, Double low, Double high) {}

	/**
	 * Rating lấy từ metadata của learning_events. Bốn mức rating chỉ tính từ lượt ôn thứ hai.
	 * Lượt đầu tính riêng trong firstReviews. Sự kiện cũ thiếu rating được gom vào unrated.
	 */
	public record Ratings(long again, long hard, long good, long easy, long firstReviews, long unrated) {}

	/** Kết quả của quiz bắt đầu trong kỳ. Quiz đang chơi nhưng quá hạn cũng được tính hết hạn. */
	public record QuizSessions(long completed, long cancelled, long expired, long inProgress) {}

	/** Dùng tên khác ở Java vì new là từ khóa. JSON giữ tên new. */
	public record Cards(@JsonProperty("new") long newCount, long learning, long relearning, long review, long mastered,
			long suspended, long dueToday) {}

	/** rated đếm các lượt ôn sau có rating. recalled đếm nhóm đó khi rating khác AGAIN. learners là số người hoạt động trong ngày. */
	public record LearningDay(String date, long reviews, long newWords, long quizAnswers, long quizCorrect, long learners,
			long rated, long recalled) {}

	public record TopicStat(long collectionId, long rootId, String rootName, long topicId, String name, long answers,
			long correct, long learners) {}

	public record HardWord(String word, long collectionId, long rootId, long topicId, String topicName, long answers,
			long wrong, long lapses, long learners) {}

	/**
	 * currentReached tính theo streak còn sống hôm nay, gồm ngày giữ streak chưa quyết toán.
	 * freeze30d đếm ngày sử dụng Streak Freeze trong 30 ngày qua.
	 */
	public record Retention(long activated, List<Cohort> cohorts, List<Long> longestReached, List<Long> currentReached,
			Freeze freeze30d, List<Segment> segments) {}

	public record Freeze(long days, long learners) {}

	public record Cohort(String weekStart, long size, List<Long> active) {}

	public record Segment(SegmentId id, long count) {}

	public enum SegmentId { STREAK_AT_RISK, IDLE_8_30, NEVER_STUDIED, PENDING_EMAIL }

	/** Coin nhận mỗi ngày bằng thưởng nhiệm vụ cộng thưởng huy hiệu. */
	public record Economy(List<CoinDay> daily, List<MissionCoin> inByMission, long inBadges, long adjustments,
			List<ItemSales> sales, long circulation) {}

	public record MissionCoin(String code, long coin) {}

	public record ItemSales(String code, long purchases, long coin, long prevPurchases) {}

	public record Scan(ScanConfig config, String modelVersion, List<ScanDay> daily, Funnel funnel,
			Reliability reliability, Latency latency, List<ErrorCount> errors, long quotaHitLearners,
			List<UnmappedLabel> unmappedLabels) {}

	/** saved để trống khi chưa có dữ liệu từ đã lưu gắn với scan nguồn. */
	public record Funnel(long submitted, long done, long withLabels, long withWord, Long saved) {}

	public record Reliability(@JsonProperty("HIGH") long high, @JsonProperty("MEDIUM") long medium,
			@JsonProperty("LOW") long low) {}

	public record Latency(Long p50Ms, Long p95Ms, Long p99Ms) {}

	public record UnmappedLabel(String label, long scans, long learners, String lastSeen) {}
}
