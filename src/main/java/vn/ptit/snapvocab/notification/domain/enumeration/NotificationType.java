package vn.ptit.snapvocab.notification.domain.enumeration;

public enum NotificationType {
	/** Nhắc ôn trong hộp thư, kèm push khi user bật. */
	SRS_REMINDER,
	/** Thông báo từ admin chỉ hiện trong hộp thư của app. */
	SYSTEM,
	/** Cảnh báo cuối ngày nếu nghỉ học làm đứt chuỗi hoặc tiêu hao một lượt giữ streak. */
	STREAK_WARNING
}
