package vn.ptit.snapvocab.shop.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Quy ước dùng chung khi ghi coin, XP, vật phẩm và nhiệm vụ. */
public final class Economy {

	/**
	 * Trần coin thưởng nhiệm vụ trong một ngày. Admin phải nêu lý do khi thay đổi làm tổng vượt trần tăng thêm.
	 */
	public static final int APPROVED_DAILY_COIN = 75;

	private static final int MAX_KEY_LENGTH = 128;

	private Economy() {
	}

	/** Lấy thời điểm server và cắt theo độ chính xác DATETIME(6) của DB. */
	public static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	public static String requireKey(String key) {
		if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
			throw new ShopException(ShopErrorCode.IDEMPOTENCY_KEY_REQUIRED,
					"Idempotency-Key header (1.." + MAX_KEY_LENGTH + " chars) is required");
		}
		return key;
	}

	/** Khóa user trước để giữ thứ tự khóa user, kho đồ rồi sổ giao dịch. */
	public static User lockUser(UserRepository userRepository, Long userId) {
		return userRepository.findByIdForUpdate(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
	}
}
