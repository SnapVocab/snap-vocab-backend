package vn.ptit.snapvocab.notification.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

	boolean existsByDedupeKey(String dedupeKey);

	/**
	 * Lọc danh sách quản trị theo loại, trạng thái thu hồi và từ khóa nếu có.
	 */
	@Query("SELECT n FROM Notification n "
			+ "WHERE (:type IS NULL OR n.type = :type) "
			+ "AND (:isRevoked IS NULL OR (:isRevoked = true AND n.revokedAt IS NOT NULL) OR (:isRevoked = false AND n.revokedAt IS NULL)) "
			+ "AND (:q IS NULL OR LOWER(n.title) LIKE :q OR LOWER(n.dedupeKey) LIKE :q OR LOWER(CAST(n.content AS string)) LIKE :q) "
			+ "ORDER BY n.id DESC")
	Page<Notification> searchAdmin(@Param("type") NotificationType type, @Param("isRevoked") Boolean isRevoked,
			@Param("q") String q, Pageable pageable);

	long countByTypeAndRevokedAtIsNull(NotificationType type);

	long countByTypeAndRevokedAtIsNotNull(NotificationType type);

	@Query("SELECT COALESCE(SUM(n.recipientCount), 0) FROM Notification n WHERE n.type = :type AND n.revokedAt IS NULL")
	long sumActiveRecipients(@Param("type") NotificationType type);

	long countByType(NotificationType type);

	/**
	 * Chọn user đã kích hoạt có giờ nhắc ôn trong khoảng kiểm tra, tính cả hai đầu.
	 * NOT EXISTS dùng dedupe_key theo user và ngày Việt Nam để bỏ user đã có nhắc ôn hôm nay.
	 * Giữ mốc đầu bao gồm 00:00 để nhắc lúc nửa đêm không bị bỏ qua.
	 */
	@Query(value = """
			SELECT s.user_id AS userId, NULL AS uiLanguage, s.push_enabled AS pushEnabled,
			       u.first_name AS firstName
			FROM user_settings s
			JOIN users u ON u.id = s.user_id
			WHERE u.activated = TRUE
			  AND s.srs_reminder_at >= :windowStart
			  AND s.srs_reminder_at <= :windowEnd
			  AND NOT EXISTS (SELECT 1 FROM notifications n
			                  WHERE n.dedupe_key = CONCAT('SRS_REMINDER:', s.user_id, ':', :todayVn))
			""", nativeQuery = true)
	List<SrsReminderCandidate> findSrsReminderCandidates(@Param("windowStart") LocalTime windowStart,
			@Param("windowEnd") LocalTime windowEnd, @Param("todayVn") LocalDate todayVn);

	/**
	 * Chọn user đã kích hoạt, có độ dài chuỗi đang lưu đạt ngưỡng và chưa có cảnh báo hôm nay.
	 * LEFT JOIN giữ cả user chưa lưu thiết lập. Job còn kiểm tra lại chuỗi hiện tại và việc đã học hôm nay.
	 */
	@Query(value = """
			SELECT u.id AS userId, NULL AS uiLanguage, s.push_enabled AS pushEnabled
			FROM users u
			LEFT JOIN user_settings s ON s.user_id = u.id
			WHERE u.activated = TRUE
			  AND u.streak_days >= :minStreak
			  AND NOT EXISTS (SELECT 1 FROM notifications n
			                  WHERE n.dedupe_key = CONCAT('STREAK_WARNING:', u.id, ':', :todayVn))
			""", nativeQuery = true)
	List<StreakWarningCandidate> findStreakWarningCandidates(@Param("minStreak") int minStreak,
			@Param("todayVn") LocalDate todayVn);

	interface StreakWarningCandidate {
		Long getUserId();

		// Phiên bản hiện tại dùng tiếng Việt mặc định vì ngôn ngữ giao diện giữ trên thiết bị.
		String getUiLanguage();

		Boolean getPushEnabled();
	}

	interface SrsReminderCandidate {
		Long getUserId();

		String getUiLanguage();

		boolean isPushEnabled();

		String getFirstName();
	}

	/**
	 * Xóa tối đa batch thông báo có loại và tuổi phù hợp.
	 * Chạy sau bước xóa các dòng hộp thư tham chiếu để thỏa khóa ngoại.
	 */
	@Modifying
	@Query(value = "DELETE FROM notifications WHERE type IN (:types) AND created_at < :cutoff LIMIT :batch",
			nativeQuery = true)
	int deleteCreatedBefore(@Param("types") Collection<String> types, @Param("cutoff") Instant cutoff,
			@Param("batch") int batch);
}
