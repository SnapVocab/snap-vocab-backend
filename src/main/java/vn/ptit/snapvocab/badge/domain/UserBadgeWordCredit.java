package vn.ptit.snapvocab.badge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Mỗi từ chuẩn hóa chỉ đóng góp một lần cho huy hiệu thêm từ của tài khoản.
 * Dùng cùng cách băm với nhiệm vụ nhưng lưu riêng. Xóa thẻ không làm mất lượt ghi nhận.
 */
@Entity
@Table(name = "user_badge_word_credits",
		uniqueConstraints = @UniqueConstraint(name = "uq_user_badge_word_credits_word",
				columnNames = {"user_id", "word_hash"}))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserBadgeWordCredit {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@JdbcTypeCode(SqlTypes.BINARY)
	@Column(name = "word_hash", nullable = false, length = 32)
	private byte[] wordHash;

	/** Thời điểm người học thêm thẻ. */
	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;
}
