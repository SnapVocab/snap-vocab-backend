package vn.ptit.snapvocab.shop.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

public final class Economy {

	public static final int APPROVED_DAILY_COIN = 75;

	private static final int MAX_KEY_LENGTH = 128;

	private Economy() {
	}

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

	public static User lockUser(UserRepository userRepository, Long userId) {
		return userRepository.findByIdForUpdate(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
	}
}
