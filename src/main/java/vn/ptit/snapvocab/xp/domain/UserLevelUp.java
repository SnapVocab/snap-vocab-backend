package vn.ptit.snapvocab.xp.domain;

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
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import vn.ptit.snapvocab.common.domain.BaseCreatedAtEntity;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Bản ghi mốc user vừa đạt khi cộng XP. Mỗi user và cấp chỉ ghi một lần để tránh cấp thưởng lại.
 * Các cấp đã đạt từ trước khi có tính năng không được ghi hoặc thưởng bù. Chỉ seen_at có thể cập nhật.
 */
@Entity
@Table(name = "user_level_ups",
		uniqueConstraints = @UniqueConstraint(name = "uq_user_level_ups_level", columnNames = {"user_id", "level_number"}),
		indexes = @Index(name = "idx_user_level_ups_unseen", columnList = "user_id, seen_at"))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserLevelUp extends BaseCreatedAtEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User user;

	@Column(name = "level_number", nullable = false)
	private Integer levelNumber;

	/** Tên cấp và phần thưởng tại thời điểm đạt. */
	@Column(length = 100)
	private String title;

	/** English copy, sent when the request asks for {@code Accept-Language: en}; null falls back to the Vietnamese. */
	@Column(name = "title_en", length = 100)
	private String titleEn;

	@Column(name = "reward_coin", nullable = false)
	private Integer rewardCoin;

	@Column(name = "reward_item_code", length = 64)
	private String rewardItemCode;

	/** Số đơn vị vật phẩm thực sự vào kho, bằng 0 nếu quy đổi coin. */
	@Column(name = "reward_item_granted", nullable = false)
	private Integer rewardItemGranted;

	/** Coin đã trả thay cho vật phẩm. */
	@Column(name = "reward_fallback_coin", nullable = false)
	private Long rewardFallbackCoin;

	/** Để trống đến lúc app đã hiển thị màn báo lên cấp. */
	@Setter
	@Column(name = "seen_at")
	private Instant seenAt;
}
