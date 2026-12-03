package vn.ptit.snapvocab.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j(topic = "SECURITY_AUDIT")
@Component
public class SecurityAuditLogger {

	public void success(String event, Long userId) {
		log.atInfo()
				.addKeyValue("event", event)
				.addKeyValue("outcome", "SUCCESS")
				.addKeyValue("userId", userId)
				.log("Security event");
	}

	public void failure(String event, String subject, String reason) {
		log.atWarn()
				.addKeyValue("event", event)
				.addKeyValue("outcome", "FAILURE")
				.addKeyValue("subjectHash", hashSubject(subject))
				.addKeyValue("reason", reason)
				.log("Security event");
	}

	public void unauthorizedAccess(String method, String path, String remoteAddress) {
		log.atWarn()
				.addKeyValue("event", "UNAUTHORIZED_ACCESS")
				.addKeyValue("outcome", "FAILURE")
				.addKeyValue("method", method)
				.addKeyValue("path", path)
				.addKeyValue("remoteAddress", remoteAddress)
				.addKeyValue("reason", "AUTHENTICATION_REQUIRED_OR_INVALID")
				.log("Security event");
	}

	private String hashSubject(String subject) {
		if (subject == null || subject.isBlank()) {
			return "unknown";
		}

		try {
			String normalizedSubject = subject.trim().toLowerCase(Locale.ROOT);
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(normalizedSubject.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}
}

