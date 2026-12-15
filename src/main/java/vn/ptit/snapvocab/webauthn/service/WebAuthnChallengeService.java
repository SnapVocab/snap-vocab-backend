package vn.ptit.snapvocab.webauthn.service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.webauthn.config.WebAuthnProperties;

/** Phát và tiêu thụ challenge WebAuthn trong Redis theo từng loại thao tác. */
@Service
@RequiredArgsConstructor
public class WebAuthnChallengeService {

	private static final String REG_CHALLENGE_PREFIX = "webauthn:reg:";
	private static final String LOGIN_CHALLENGE_PREFIX = "webauthn:login:";
	private static final int CHALLENGE_BYTES = 32;

	private final SecureRandom secureRandom = new SecureRandom();
	private final RedissonClient redissonClient;
	private final WebAuthnProperties properties;

	public record LoginChallenge(String challengeId, String challenge) {}

	/** Tạo challenge ngẫu nhiên 32 byte, mã hóa Base64URL và lưu Redis theo userId với TTL ngắn. */
	public String createRegistrationChallenge(Long userId) {
		String challenge = generateChallenge();

		redissonClient.<String>getBucket(REG_CHALLENGE_PREFIX + userId)
				.set(challenge, properties.getChallengeTtlSeconds(), TimeUnit.SECONDS);

		return challenge;
	}

	/** Lấy và xóa challenge đăng ký trong cùng thao tác để chỉ dùng được một lần. */
	public String consumeRegistrationChallenge(Long userId) {
		String challenge = redissonClient.<String>getBucket(REG_CHALLENGE_PREFIX + userId)
				.getAndDelete();

		if (challenge == null || challenge.isBlank()) {
			throw new BadRequestAlertException("Registration challenge is missing or expired");
		}

		return challenge;
	}

	/** Tạo challenge đăng nhập dùng một lần. Redis tra theo challengeId vì bước này có thể chưa biết user. */
	public LoginChallenge createLoginChallenge() {
		String challengeId = UUID.randomUUID().toString();
		String challenge = generateChallenge();

		redissonClient.<String>getBucket(LOGIN_CHALLENGE_PREFIX + challengeId)
				.set(challenge, properties.getChallengeTtlSeconds(), TimeUnit.SECONDS);

		return new LoginChallenge(challengeId, challenge);
	}

	/** Lấy rồi xóa challenge đăng nhập ngay. Lượt verify tiếp theo phải xin challenge mới. */
	public String consumeLoginChallenge(String challengeId) {
		String challenge = redissonClient.<String>getBucket(LOGIN_CHALLENGE_PREFIX + challengeId)
				.getAndDelete();

		if (challenge == null || challenge.isBlank()) {
			throw new BadRequestAlertException("Login challenge is missing or expired");
		}

		return challenge;
	}

	private String generateChallenge() {
		byte[] bytes = new byte[CHALLENGE_BYTES];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}

