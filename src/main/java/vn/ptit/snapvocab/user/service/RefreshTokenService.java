package vn.ptit.snapvocab.user.service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;

/** Quản lý refresh token theo tài khoản, gồm phát hành, tra cứu và thu hồi. */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

	private final String REFRESH_TOKEN_PREFIX = "refresh_token:";
	private final RedissonClient redissonClient;

	@Value("${jwt.refresh-expiration}")
	private Long refreshValidityInSeconds;

	/** Tạo và lưu refresh token mới để user có thể làm mới phiên sau khi access token hết hạn. */
	public String createRefreshToken(String username) {
		String token = UUID.randomUUID().toString();

		redissonClient.<String>getBucket(REFRESH_TOKEN_PREFIX + token)
				.set(username, refreshValidityInSeconds, TimeUnit.SECONDS);

		return token;
	}

	/** Tra username của refresh token còn hiệu lực. */
	public String getUsernameFromToken(String token) {
		String username = redissonClient.<String>getBucket(REFRESH_TOKEN_PREFIX + token).get();

		if (username == null || username.isEmpty()) {
			throw new BadRequestAlertException("Token invalid or expired");
		}

		return username;
	}

	/** Thu hồi refresh token được gửi trong request refresh hoặc đăng xuất. */
	public void revokeToken(String token) {
		redissonClient.<String>getBucket(REFRESH_TOKEN_PREFIX + token).delete();
	}

	/** Thu hồi tất cả refresh token của tài khoản khi cần kết thúc các phiên cũ. */
	public void revokeAllTokens(String username) {
		redissonClient.getKeys()
				.getKeysByPattern(REFRESH_TOKEN_PREFIX + "*")
				.forEach(key -> {
					String value = redissonClient.<String>getBucket(key).get();
					if (username.equals(value)) {
						redissonClient.getBucket(key).delete();
					}
				});
	}
}

