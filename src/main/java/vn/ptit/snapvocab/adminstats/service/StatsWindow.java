package vn.ptit.snapvocab.adminstats.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Khoảng N ngày tính từ hôm nay lùi N − 1 ngày. Mỗi ngày lấy từ đầu ngày đến trước đầu ngày kế tiếp theo múi giờ đã chọn.
 */
public record StatsWindow(LocalDate today, ZoneId zone) {

	public static StatsWindow now(ZoneId zone) {
		return at(Instant.now(), zone);
	}

	public static StatsWindow at(Instant now, ZoneId zone) {
		return new StatsWindow(LocalDate.ofInstant(now, zone), zone);
	}

	/** Ngày đầu của khoảng n ngày kết thúc vào hôm nay. */
	public LocalDate from(int n) {
		return today.minusDays(n - 1L);
	}

	public Instant start(LocalDate day) {
		return day.atStartOfDay(zone).toInstant();
	}

	public Instant end(LocalDate day) {
		return start(day.plusDays(1));
	}

	/** Liệt kê từng ngày của khoảng n ngày, cũ nhất trước, theo định dạng yyyy-MM-dd. */
	public List<String> days(int n) {
		return from(n).datesUntil(today.plusDays(1)).map(LocalDate::toString).toList();
	}
}
