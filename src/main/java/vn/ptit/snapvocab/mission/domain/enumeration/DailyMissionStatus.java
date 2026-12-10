package vn.ptit.snapvocab.mission.domain.enumeration;

/** Trạng thái được lưu trong DB. Hết hạn được suy ra khi ngày nhiệm vụ đã qua và chưa nhận thưởng. */
public enum DailyMissionStatus {
	IN_PROGRESS,
	COMPLETED,
	CLAIMED
}
