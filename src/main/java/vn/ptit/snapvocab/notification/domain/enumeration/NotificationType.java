package vn.ptit.snapvocab.notification.domain.enumeration;

public enum NotificationType {
	/** Nhắc ôn trong hộp thư, kèm push khi user bật. */
	SRS_REMINDER,
	/** Thông báo từ admin chỉ hiện trong hộp thư của app. */
	SYSTEM,
	/** Cảnh báo cuối ngày nếu nghỉ học làm đứt chuỗi hoặc tiêu hao một lượt giữ streak. */
	STREAK_WARNING,
	/** One learner reached a level: in-app only. Not an admin message, so it stays off Admin › Thông báo. */
	LEVEL_UP,
	/** One learner's scan finished: in-app, plus push. Not an admin message either. */
	SCAN_RESULT
}
