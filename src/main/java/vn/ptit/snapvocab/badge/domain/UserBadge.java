package vn.ptit.snapvocab.badge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseCreatedAtEntity;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Một huy hiệu đã trao cho người học. Chỉ ghi thêm một lần, sau đó có thể cập nhật seen_at.
 * created_at là lúc sync mở huy hiệu chứ không phải lúc thực hiện hành động đủ ngưỡng.
 */
@Entity
@Table(name = "user_badges",
		uniqueConstraints = @UniqueConstraint(name = "uq_user_badges_badge", columnNames = {"user_id", "badge_id"}),
		indexes = {
				@Index(name = "idx_user_badges_badge", columnList = "badge_id"),
				@Index(name = "idx_user_badges_user_seen", columnList = "user_id, seen_at")
		})
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserBadge extends BaseCreatedAtEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "badge_id", nullable = false)
	private Badge badge;

	/** Thông tin thưởng tại lúc trao. Các huy hiệu cũ có thể để trống vì không được cấp thưởng bù. */
	@Column(name = "reward_coin")
	private Integer rewardCoin;

	@Column(name = "reward_xp")
	private Integer rewardXp;

	@Column(name = "reward_item_code", length = 64)
	private String rewardItemCode;

	/**
	 * False nếu user đã có khung. Khung không cộng dồn và không quy đổi thành coin.
	 * Khung đã gắn vào thưởng vẫn có thể được trao sau khi lưu trữ. Chỉ bước gắn mới đòi item PUBLISHED.
	 */
	@Column(name = "reward_item_granted")
	private Boolean rewardItemGranted;

	/** Để trống đến khi app báo người học đã xem thông báo huy hiệu mới. */
	@Setter
	@Column(name = "seen_at")
	private Instant seenAt;
}
