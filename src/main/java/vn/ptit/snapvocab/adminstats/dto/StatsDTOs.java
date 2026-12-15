package vn.ptit.snapvocab.adminstats.dto;

import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;

/** Các DTO dùng chung cho Dashboard và Analytics. */
public final class StatsDTOs {

	private StatsDTOs() {
	}

	public record ScanConfig(int workers, int queueCapacity, int quotaPerDay, String minReliability) {}

	public record ScanDay(String date, long done, long failed) {}

	public record ErrorCount(ScanErrorCode code, long count) {}

	public record CoinDay(String date, long coinIn, long coinOut) {}

	/**
	 * Các ngưỡng giúp admin đọc chỉ số và đánh dấu mục cần xem xét.
	 * Tỷ lệ nằm trong khoảng 0 đến 1. Khoảng giá trị coin tính cả hai đầu, mức tối thiểu để so xu hướng theo đơn vị của từng chỉ số.
	 */
	public record Thresholds(int endingSoonDays, int endingUrgentDays, int staleDraftDays, int missionWindowDays,
			double missionMinRate, int missionMinAssigned, int minRateSample, int retentionMinLearners,
			double hardTopicRate, int recallGroupMinReviews, int recallGroupMinLearners, double coinBandLow,
			double coinBandHigh, double trendRate, int trendMinPrev) {

		// Các ngưỡng hiện là hằng số, nên thay đổi cần triển khai phiên bản backend mới.
		public static final Thresholds APPROVED = new Thresholds(7, 2, 14, 7, 0.25, 20, 20, 200, 0.6, 150, 30, 0.5, 0.9,
				0.15, 20);
	}
}
