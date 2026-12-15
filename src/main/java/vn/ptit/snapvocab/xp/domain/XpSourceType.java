package vn.ptit.snapvocab.xp.domain;

public enum XpSourceType {
	FLASHCARD_REVIEW(true),
	QUIZ(true),
	PRONUNCIATION(true),
	SAVE_WORD(false),
	MISSION_REWARD(false),
	BADGE_REWARD(false),
	ADMIN_ADJUSTMENT(false);

	/** Booster chỉ áp dụng cho nguồn XP từ các hoạt động được hỗ trợ. */
	private final boolean boostable;

	XpSourceType(boolean boostable) {
		this.boostable = boostable;
	}

	public boolean isBoostable() {
		return boostable;
	}
}
