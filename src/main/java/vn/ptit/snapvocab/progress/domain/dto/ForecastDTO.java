package vn.ptit.snapvocab.progress.domain.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Dự báo khả năng nhớ trên màn hình tiến độ.
 * @param retentionNow xác suất nhớ trung bình hiện tại, rỗng khi không có thẻ đã học.
 * @param cardsTracked số thẻ đã học và không bị tạm ngừng.
 */
public record ForecastDTO(List<Day> days, Double retentionNow, int cardsTracked, BestTime bestTime) {

	/**
	 * Một ngày trong dự báo bảy ngày theo giờ Việt Nam. dueCount đếm thẻ đến hạn, ngày đầu gộp cả thẻ quá hạn.
	 * retention là xác suất nhớ trung bình cuối ngày nếu không ôn thêm.
	 */
	public record Day(LocalDate date, int dueCount, Double retention) {
	}

	/**
	 * Chia lượt ôn thành khung bốn giờ, rồi xem thẻ còn nhớ ở lần ôn sau cách ít nhất 12 giờ.
	 * bestStartHour để trống khi chưa đủ dữ liệu.
	 */
	public record BestTime(boolean enoughData, int pairs, int minPairs, Integer bestStartHour, List<Slot> slots) {
	}

	/** Tỷ lệ nhớ từ 0 đến 1. Để trống nếu khung giờ có quá ít lượt ôn hợp lệ. */
	public record Slot(int startHour, int reviews, Double recallRate) {
	}
}
