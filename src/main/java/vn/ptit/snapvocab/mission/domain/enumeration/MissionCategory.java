package vn.ptit.snapvocab.mission.domain.enumeration;

public enum MissionCategory {
	SCAN,
	VOCABULARY,
	FLASHCARD,
	SRS,
	QUIZ,
	PRONUNCIATION,
	RETENTION,
	SHOP;

	/** Nhóm học cốt lõi dùng để bù cho các vị trí 1–4 chưa có mẫu phù hợp. */
	public boolean isCore() {
		return this != RETENTION && this != SHOP;
	}
}
