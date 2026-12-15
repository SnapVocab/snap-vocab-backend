package vn.ptit.snapvocab.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.Length;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.ptit.snapvocab.common.domain.BaseCreatedAtEntity;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;

/** Nội dung thông báo đã dựng xong. Mỗi người nhận có một dòng UserNotification. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "notifications",
		uniqueConstraints = @UniqueConstraint(name = "uq_notifications_dedupe_key", columnNames = "dedupe_key"),
		indexes = {
				@Index(name = "idx_notifications_created_at", columnList = "created_at"),
				@Index(name = "idx_notifications_revoked_at", columnList = "revoked_at"),
				@Index(name = "idx_notifications_type_created", columnList = "type, created_at")
		})
public class Notification extends BaseCreatedAtEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 255)
	private String title;

	/** Nội dung văn bản mà app có thể hiển thị trực tiếp. */
	@Lob
	@Column(nullable = false, length = Length.LONG32)
	private String content;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30)
	private NotificationType type;

	/** Đích mở khi bấm thông báo. Để trống nếu không điều hướng. */
	@Column(length = 100)
	private String route;

	/** Khóa duy nhất để các job chạy đồng thời và các request gửi lại dùng chung một thông báo. */
	@Column(name = "dedupe_key", length = 120)
	private String dedupeKey;

	@Builder.Default
	// Giá trị mặc định 0 để có thể tạo thông báo trước khi xác định số người nhận.
	@ColumnDefault("0")
	@Column(name = "recipient_count", nullable = false)
	private int recipientCount = 0;

	@Column(name = "revoked_at")
	private Instant revokedAt;

	@Column(name = "revoked_by", length = 255)
	private String revokedBy;

	@Column(name = "recall_reason", length = 500)
	private String recallReason;

	public boolean isRevoked() {
		return revokedAt != null;
	}

	public void revoke(String revokedBy, String reason, Instant when) {
		this.revokedAt = when;
		this.revokedBy = revokedBy;
		this.recallReason = reason;
	}

	public void setRecipientCount(int recipientCount) {
		this.recipientCount = recipientCount;
	}

	/** Tạo khóa nhắc ôn cùng định dạng với truy vấn kiểm tra đã gửi hôm nay. */
	public static String srsReminderDedupeKey(Long userId, LocalDate dayVn) {
		return "SRS_REMINDER:" + userId + ":" + dayVn;
	}

	/** Tạo khóa cảnh báo streak cùng định dạng với truy vấn kiểm tra đã gửi hôm nay. */
	public static String streakWarningDedupeKey(Long userId, LocalDate dayVn) {
		return "STREAK_WARNING:" + userId + ":" + dayVn;
	}

	public static String systemDedupeKey(String key) {
		return "SYSTEM:" + key;
	}
}
