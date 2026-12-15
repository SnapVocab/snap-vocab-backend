package vn.ptit.snapvocab.notification.domain.enumeration;

/** notification.md §2. */
public enum NotificationType {
	/** Daily review reminder: in-app, plus push when enabled. */
	SRS_REMINDER,
	/** Admin message: in-app only. */
	SYSTEM,
	/** 21:00 warning that today's missed study day ends the streak or uses a Streak Freeze: in-app, plus push. */
	STREAK_WARNING,
	/** One learner reached a level: in-app only. Not an admin message, so it stays off Admin › Thông báo. */
	LEVEL_UP,
	/** One learner's scan finished: in-app, plus push. Not an admin message either. */
	SCAN_RESULT
}
