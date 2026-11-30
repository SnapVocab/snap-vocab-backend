package vn.ptit.snapvocab.adminstats.dto;

import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;

/** Records shared by the Dashboard and Analytics responses (admin_overview_backend.md §3.2). */
public final class StatsDTOs {

	private StatsDTOs() {
	}

	public record ScanConfig(int workers, int queueCapacity, int quotaPerDay, String minReliability) {}

	public record ScanDay(String date, long done, long failed) {}

	public record ErrorCount(ScanErrorCode code, long count) {}

	public record CoinDay(String date, long coinIn, long coinOut) {}

	/**
	 * Reading thresholds the PO approved 2026-11-29 (OQ-DASH-01, OQ-ANL-01, PD-ANL-03): when Admin flags something for
	 * a look. Nothing blocks on them. Scan thresholds are not here: their decision waits for the scan round.
	 * Rates are 0–1; the coin band is inclusive at both ends; trendMinPrev is in the metric's own unit.
	 */
	public record Thresholds(int endingSoonDays, int endingUrgentDays, int staleDraftDays, int missionWindowDays,
			double missionMinRate, int missionMinAssigned, int minRateSample, int retentionMinLearners,
			double hardTopicRate, int recallGroupMinReviews, int recallGroupMinLearners, double coinBandLow,
			double coinBandHigh, double trendRate, int trendMinPrev) {

		// ponytail: constants, so a new value is a backend deploy; move to application.yaml if the PO tunes them often.
		public static final Thresholds APPROVED = new Thresholds(7, 2, 14, 7, 0.25, 20, 20, 200, 0.6, 150, 30, 0.5, 0.9,
				0.15, 20);
	}
}
