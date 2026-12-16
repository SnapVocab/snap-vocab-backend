package vn.ptit.snapvocab.common.util;

import java.util.Locale;
import org.springframework.http.HttpHeaders;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Catalog copy (badge, mission and Shop item names, level titles) is authored in Vietnamese with an optional English
 * twin. The app sends {@code Accept-Language} with the learner's language; anything else (no header, a Vietnamese
 * one, a background job) keeps the Vietnamese, as before English existed.
 */
public final class LocalizedText {

	private LocalizedText() {
	}

	public static String pick(String vi, String en) {
		return en != null && !en.isBlank() && wantsEnglish() ? en : vi;
	}

	private static boolean wantsEnglish() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
				&& String.valueOf(attributes.getRequest().getHeader(HttpHeaders.ACCEPT_LANGUAGE))
						.toLowerCase(Locale.ROOT).startsWith("en");
	}
}
