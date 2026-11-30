package vn.ptit.snapvocab.share.service;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Share codes look like "SV-K7QM-4XPA": 8 random characters with no 0/O or 1/I/L to misread. They are stored
 * without the prefix and dashes. A learner may paste the whole share message; the code is picked out of it.
 */
public final class ShareCodes {

	public static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
	public static final int LENGTH = 8;
	private static final String PREFIX = "SV";

	/** "SV-K7QM-4XPA", "sv k7qm 4xpa", "SVK7QM4XPA" anywhere in a message. */
	private static final Pattern WITH_PREFIX = Pattern.compile(
			"(?<![A-Z0-9])SV[\\s\\-_.]*([A-Z0-9]{4})[\\s\\-_.]*([A-Z0-9]{4})(?![A-Z0-9])");
	/** "K7QM-4XPA" or "K7QM4XPA" when typed alone, without the prefix. */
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

	/** "K7QM4XPA" → "SV-K7QM-4XPA". */
	public static String display(String code) {
		return PREFIX + "-" + code.substring(0, 4) + "-" + code.substring(4);
	}

	/**
	 * The stored form of the code inside {@code input}, or empty when there is none or it uses characters a code
	 * never has. Accepts a whole pasted share message.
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
