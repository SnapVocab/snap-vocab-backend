package vn.ptit.snapvocab.user.service;

import java.security.SecureRandom;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import vn.ptit.snapvocab.common.constant.OtpPurpose;

/** Quản lý mã dùng một lần theo email và mục đích, gồm cấp mã, kiểm tra và tiêu thụ. */
@Service
@RequiredArgsConstructor
public class OTPService {

	private static final String OTP_PREFIX = "otp:";
	private static final String ATTEMPTS_PREFIX = "otp-attempts:";
	private static final int OTP_TTL = 5;
	/**
	 * Giới hạn số lần nhập sai của mỗi mã sáu chữ số. Bước kiểm tra mã và bước dùng mã chia sẻ cùng bộ đếm.
	 */
	static final int MAX_WRONG_ATTEMPTS = 5;
	private final RedissonClient redissonClient;

	/** Cấp mã mới và lưu với mục đích, thời hạn sử dụng tương ứng. */
	public String saveOtp(String email, OtpPurpose otpPurpose) {
		String key = buildKey(email, otpPurpose);
		SecureRandom secureRandom = new SecureRandom();
		int otp = 100000 + secureRandom.nextInt(900000);
		String code = String.valueOf(otp);
		redissonClient.<String>getBucket(key).set(code, Duration.ofMinutes(OTP_TTL));
		// Khi phát mã mới, đặt lại bộ đếm nhập sai.
		redissonClient.getAtomicLong(attemptsKey(email, otpPurpose)).delete();
		return code;
	}

	private String buildKey(String email, OtpPurpose otpPurpose) {
		// Redis tách các mã theo mục đích và email, ví dụ otp:SIGNUP_VERIFY:email.
		return OTP_PREFIX + otpPurpose.toString() + ":" + email;
	}

	private String attemptsKey(String email, OtpPurpose otpPurpose) {
		return ATTEMPTS_PREFIX + otpPurpose.toString() + ":" + email;
	}

	/** Kiểm tra và tiêu thụ mã nếu đúng. */
	public boolean verifyOtp(String email, String code, OtpPurpose otpPurpose) {
		if (!matches(email, code, otpPurpose)) {
			return false;
		}
		redissonClient.<String>getBucket(buildKey(email, otpPurpose)).delete();
		redissonClient.getAtomicLong(attemptsKey(email, otpPurpose)).delete();
		return true;
	}

	/**
	 * Kiểm tra mã để app có thể báo sai trước khi nhập mật khẩu mới. Mã đúng vẫn dùng được ở bước đặt mật khẩu.
	 * Các lần nhập sai dùng cùng giới hạn với {@link #verifyOtp}.
	 */
	public boolean checkOtp(String email, String code, OtpPurpose otpPurpose) {
		return matches(email, code, otpPurpose);
	}

	private boolean matches(String email, String code, OtpPurpose otpPurpose) {
		String key = buildKey(email, otpPurpose);
		String savedOtp = redissonClient.<String>getBucket(key).get();
		if (savedOtp == null) {
			return false;
		}
		if (savedOtp.equals(code)) {
			return true;
		}
		RAtomicLong attempts = redissonClient.getAtomicLong(attemptsKey(email, otpPurpose));
		long wrong = attempts.incrementAndGet();
		if (wrong == 1) {
			attempts.expire(Duration.ofMinutes(OTP_TTL));
		}
		if (wrong >= MAX_WRONG_ATTEMPTS) {
			// Mã đã vượt quá số lần thử. User cần xin mã mới.
			redissonClient.<String>getBucket(key).delete();
			attempts.delete();
		}
		return false;
	}
}
