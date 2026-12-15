package vn.ptit.snapvocab.study.domain.dto;

/**
 * Dữ liệu dùng chung cho khu vực Hôm nay của tab Học và lối tắt ở trang chính.
 * @param dueCount số thẻ đến hạn có thể học sau khi áp hạn mức từng bộ, gồm lượt học lại trong ngày.
 * @param newCount số thẻ mới có thể học, cộng một lần cho mỗi bộ.
 * @param sessionCount kích thước phiên kế tiếp sau giới hạn lô.
 * @param studiedToday số thẻ khác nhau đã ôn hôm nay.
 * @param newPerDay tổng hạn mức thẻ mới của các bộ đang học.
 * @param backlog trường tương thích với app cũ, để false khi áp hạn mức từng bộ.
 * @param returning trường tương thích với app cũ, để false khi áp hạn mức từng bộ.
 * @param dueTomorrow số thẻ đến hạn trước khi hết ngày mai, theo giờ học.
 * @param totalWords số từ trong thư viện của người học.
 */
public record StudyTodayDTO(
		long dueCount,
		int newCount,
		int sessionCount,
		int studiedToday,
		int newPerDay,
		boolean backlog,
		boolean returning,
		long dueTomorrow,
		long totalWords
) {
}
