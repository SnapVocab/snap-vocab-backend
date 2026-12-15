package vn.ptit.snapvocab.share.service;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tạo mã ngẫu nhiên dạng SV-K7QM-4XPA và tránh ký tự dễ nhầm như 0/O hoặc 1/I/L.
 * DB giữ tám ký tự lõi. Người học có thể dán cả tin nhắn chứa mã.
 */
public final class ShareCodes {

	public static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	public static final int LENGTH = 8;
	private static final String PREFIX = "SV";

	/** Nhận dạng mã có tiền tố trong tin nhắn, kể cả khi khác hoa thường hoặc cách đặt dấu nối. */
	private static final Pattern WITH_PREFIX = Pattern.compile(
			"(?<![A-Z0-9])SV[\\s\\-_.]*([A-Z0-9]{4})[\\s\\-_.]*([A-Z0-9]{4})(?![A-Z0-9])");
	/** Cho phép nhập riêng tám ký tự lõi khi không kèm lời nhắn. */
	private static final Pattern BARE = Pattern.compile("^([A-Z0-9]{4})[\\s\\-_.]*([A-Z0-9]{4})$");

	private ShareCodes() {
	}

	public static String generate(Random random) {
		StringBuilder code = new StringBuilder(LENGTH);
		for (int i = 0; i < LENGTH; i++) {
			code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
		}
		return code.toString();
	}

	public static String generate() {
		return generate(new SecureRandom());
	}

	/** Định dạng mã để hiển thị. Ví dụ K7QM4XPA thành SV-K7QM-4XPA. */
	public static String display(String code) {
		return PREFIX + "-" + code.substring(0, 4) + "-" + code.substring(4);
	}

	/**
	 * Tách và chuẩn hóa mã để tra DB. Trả rỗng nếu input không chứa mã có ký tự hợp lệ.
	 */
	public static Optional<String> extract(String input) {
		if (input == null) {
			return Optional.empty();
		}
		String text = input.toUpperCase(Locale.ROOT).trim();
		Matcher prefixed = WITH_PREFIX.matcher(text);
		while (prefixed.find()) {
			String code = prefixed.group(1) + prefixed.group(2);
			if (valid(code)) {
				return Optional.of(code);
			}
		}
		Matcher bare = BARE.matcher(text);
		if (bare.matches()) {
			String code = bare.group(1) + bare.group(2);
			return valid(code) ? Optional.of(code) : Optional.empty();
		}
		return Optional.empty();
	}

	static boolean valid(String code) {
		if (code.length() != LENGTH) {
			return false;
		}
		for (char c : code.toCharArray()) {
			if (ALPHABET.indexOf(c) < 0) {
				return false;
			}
		}
		return true;
	}
}
