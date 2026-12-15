package vn.ptit.snapvocab.notification.service;

/**
 * Dựng nội dung cảnh báo khi tạo thông báo. Nếu freezeLeft còn lượt, nhắc user rằng hôm nay sẽ dùng một lượt để giữ chuỗi.
 */
public final class StreakWarningTemplate {

	private StreakWarningTemplate() {
	}

	/** Dùng tiếng Việt nếu language rỗng hoặc khác en. */
	public static SrsReminderTemplate.Rendered render(String language, int streak, boolean freezeLeft) {
		if ("en".equals(language)) {
			String body = freezeLeft
					? "You haven't studied today. If you don't before midnight, 1 Streak Freeze will keep your chain."
					: "You haven't studied today. Study before midnight to keep your " + streak + "-day streak!";
			return new SrsReminderTemplate.Rendered("Keep your " + streak + "-day streak!", body);
		}
		String body = freezeLeft
				? "Bạn chưa học hôm nay. Nếu không học trước 0 giờ, 1 Đóng băng chuỗi sẽ được dùng để giữ chuỗi."
				: "Bạn chưa học hôm nay. Học trước 0 giờ để giữ chuỗi " + streak + " ngày nhé!";
		return new SrsReminderTemplate.Rendered("Giữ chuỗi " + streak + " ngày nhé!", body);
	}
}
