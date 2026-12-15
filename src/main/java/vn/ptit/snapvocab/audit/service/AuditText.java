package vn.ptit.snapvocab.audit.service;

import java.text.Normalizer;
import java.util.Locale;

/** Bỏ dấu và chuẩn hóa chuỗi để bộ lọc tìm kiếm khớp với cách xử lý của trang admin. */
public final class AuditText {

	private AuditText() {
	}

	/** "Bậc Thầy Hoàng Kim" → "bac thay hoang kim", "Đặng" → "dang". */
	public static String fold(String s) {
		String noMarks = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
		return noMarks.replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT);
	}

	/** Dùng dấu chấm than làm ký tự thoát khi tạo mẫu LIKE từ q. */
	public static String likePattern(String q) {
		String folded = fold(q.strip()).replace("!", "!!").replace("%", "!%").replace("_", "!_");
		return "%" + folded + "%";
	}

	public static String cut(String s, int max) {
		return s == null || s.length() <= max ? s : s.substring(0, max);
	}
}
