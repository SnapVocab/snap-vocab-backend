package vn.ptit.snapvocab.notification.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;

/** Các truy vấn dành cho người học phải lọc cả user ID lấy từ token. */
@Repository
public interface UserNotificationRepository extends JpaRepository<UserNotification, Long> {

	/** Xếp mới nhất trước. Trang đầu truyền Long.MAX_VALUE làm mốc. */
	@EntityGraph(attributePaths = "notification")
	List<UserNotification> findByUserIdAndIdLessThanOrderByIdDesc(Long userId, Long cursor, Limit limit);

	/** Đếm thông báo chưa đọc của user. */
	long countByUserIdAndIsReadFalse(Long userId);

	/** Trả rỗng nếu ID không có hoặc thuộc người khác. API xử lý cả hai là 404. */
	Optional<UserNotification> findByIdAndUserId(Long id, Long userId);

	/** Đánh dấu toàn bộ thông báo chưa đọc của user. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE UserNotification un SET un.isRead = true, un.readAt = :now "
			+ "WHERE un.user.id = :userId AND un.isRead = false")
	int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

	/**
	 * INSERT SELECT tạo một dòng hộp thư chưa đọc cho mỗi tài khoản đang kích hoạt tại lúc chạy.
	 * Giá trị trả về là số dòng đã tạo, dùng làm số người nhận.
	 */
	@Modifying
	@Query(value = "INSERT INTO user_notifications (user_id, notification_id, is_read) "
			+ "SELECT id, :notificationId, FALSE FROM users WHERE activated = TRUE", nativeQuery = true)
	int fanOut(@Param("notificationId") Long notificationId);

	/**
	 * Thông báo nhắc mới thay thế các nhắc cũ cùng loại còn chưa đọc để hộp thư không dồn hàng loạt nhắc đã lỗi thời.
	 */
	@Modifying
	@Query("UPDATE UserNotification un SET un.isRead = true, un.readAt = :now WHERE un.user.id = :userId "
			+ "AND un.isRead = false AND un.notification.id IN "
			+ "(SELECT n.id FROM Notification n WHERE n.type = :type)")
	int markUnreadOfTypeRead(@Param("userId") Long userId, @Param("type") NotificationType type,
			@Param("now") Instant now);

	/**
	 * Xóa theo lô các dòng hộp thư tham chiếu tới thông báo cũ thuộc các loại cần dọn.
	 * Gọi đến khi số dòng xóa nhỏ hơn batch rồi mới xóa thông báo gốc.
	 */
	@Modifying
	@Query(value = "DELETE FROM user_notifications WHERE notification_id IN "
			+ "(SELECT id FROM notifications WHERE type IN (:types) AND created_at < :cutoff) LIMIT :batch",
			nativeQuery = true)
	int deleteOfNotificationsCreatedBefore(@Param("types") Collection<String> types, @Param("cutoff") Instant cutoff,
			@Param("batch") int batch);

	/**
	 * Gỡ các dòng hộp thư trỏ đến thông báo bị thu hồi.
	 */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("DELETE FROM UserNotification un WHERE un.notification.id = :notificationId")
	int deleteByNotificationId(@Param("notificationId") Long notificationId);

	long countByNotificationIdAndIsReadTrue(Long notificationId);

	@Query("SELECT COUNT(un) FROM UserNotification un "
			+ "WHERE un.isRead = true AND un.notification.type = :type AND un.notification.revokedAt IS NULL")
	long countReadOfActive(@Param("type") NotificationType type);

	long countByNotificationId(Long notificationId);

	@Query("SELECT un.notification.id AS notificationId, COUNT(un.id) AS readCount "
			+ "FROM UserNotification un WHERE un.notification.id IN (:notificationIds) AND un.isRead = true "
			+ "GROUP BY un.notification.id")
	List<NotificationReadCount> countReadByNotificationIds(@Param("notificationIds") Collection<Long> notificationIds);

	interface NotificationReadCount {
		Long getNotificationId();
		Long getReadCount();
	}
}
