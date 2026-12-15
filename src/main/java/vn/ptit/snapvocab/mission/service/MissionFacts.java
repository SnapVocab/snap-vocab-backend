package vn.ptit.snapvocab.mission.service;

/** Dữ liệu của hành động học để so với điều kiện đã lưu trên nhiệm vụ. */
public record MissionFacts(int totalUnits, int correctCount, int requestedCount, boolean quizReady, byte[] wordHash) {

	public static final MissionFacts NONE = new MissionFacts(0, 0, 0, false, null);

	public static MissionFacts quiz(int totalUnits, int correctCount, int requestedCount) {
		return new MissionFacts(totalUnits, correctCount, requestedCount, false, null);
	}

	/** wordHash rỗng nếu thẻ thiếu dữ liệu để dùng cho quiz. */
	public static MissionFacts topicItem(byte[] wordHash) {
		return new MissionFacts(0, 0, 0, wordHash != null, wordHash);
	}
}
