package vn.ptit.snapvocab.notification.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.notification.domain.DeviceToken;

@Repository
public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	/** Tra chủ cũ của token trước khi upsert để ghi chỉ số thiết bị chuyển tài khoản. */
	@Query("SELECT d.user.id FROM DeviceToken d WHERE d.token = :token")
	Optional<Long> findOwnerId(@Param("token") String token);

	/**
	 * Thêm token thiết bị mới. Nếu token trùng, cập nhật chủ sở hữu, nền tảng và lần gặp gần nhất.
	 * Xử lý đăng nhập đổi tài khoản trên cùng thiết bị trong một lệnh ghi, giữ nguyên thời điểm tạo cũ.
	 */
	@Modifying
	@Query(value = """
			INSERT INTO device_tokens (user_id, token, platform, created_at, last_seen_at)
			VALUES (:userId, :token, :platform, :now, :now)
			ON DUPLICATE KEY UPDATE user_id = :userId, platform = :platform, last_seen_at = :now
			""", nativeQuery = true)
	int upsert(@Param("userId") Long userId, @Param("token") String token, @Param("platform") String platform,
			@Param("now") Instant now);

	/** Lấy mọi thiết bị của user để gửi push. */
	@Query("SELECT d.token FROM DeviceToken d WHERE d.user.id = :userId")
	List<String> findTokensByUserId(@Param("userId") Long userId);

	/** Chỉ xóa token thuộc tài khoản gọi. Trả 0 nếu token không có hoặc thuộc người khác. */
	@Modifying
	@Query("DELETE FROM DeviceToken d WHERE d.token = :token AND d.user.id = :userId")
	int deleteOwned(@Param("token") String token, @Param("userId") Long userId);

	/** Xóa token mà Expo báo thiết bị chưa đăng ký hoặc đã hủy đăng ký. */
	@Modifying
	@Query("DELETE FROM DeviceToken d WHERE d.token IN :tokens")
	int deleteByTokens(@Param("tokens") Collection<String> tokens);

	/** Tìm hoặc dọn token thiết bị không đăng ký lại trong 60 ngày. */
	@Modifying
	@Query("DELETE FROM DeviceToken d WHERE d.lastSeenAt < :cutoff")
	int deleteNotSeenSince(@Param("cutoff") Instant cutoff);
}
