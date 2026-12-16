package vn.ptit.snapvocab.badge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.ptit.snapvocab.badge.domain.enumeration.BadgeMetric;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;

/**
 * Định nghĩa huy hiệu. Mã, chỉ số và ngưỡng được cố định sau khi tạo. Tắt huy hiệu sẽ dừng trao mới, người đã đạt vẫn xem được.
 */
@Entity
@Table(name = "badges",
		uniqueConstraints = {
				@UniqueConstraint(name = "uq_badges_code", columnNames = "code"),
				@UniqueConstraint(name = "uq_badges_metric_threshold", columnNames = {"metric", "threshold"})})
@Check(name = "chk_badges_threshold", constraints = "threshold >= 1")
@Check(name = "chk_badges_reward", constraints = "reward_coin >= 0 AND reward_xp >= 0")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Badge extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 64, updatable = false)
	private String code;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(nullable = false, length = 255)
	private String description;

	/** English copy, sent when the request asks for {@code Accept-Language: en}; null falls back to the Vietnamese. */
	@Column(name = "name_en", length = 100)
	private String nameEn;

	@Column(name = "description_en", length = 255)
	private String descriptionEn;

	@Enumerated(EnumType.STRING)
	@JdbcTypeCode(SqlTypes.VARCHAR)
	@Column(nullable = false, length = 30, updatable = false)
	private BadgeMetric metric;

	@Column(nullable = false, updatable = false)
	private Integer threshold;

	/** Object key của ảnh huy hiệu trong MinIO. App nhận URL đọc ảnh từ bước ánh xạ. */
	@Column(name = "image_key", length = 255)
	private String imageKey;

	@Column(name = "sort_order", nullable = false)
	private Integer sortOrder;

	@Column(name = "is_active", nullable = false)
	@ColumnDefault("true")
	@Builder.Default
	private Boolean active = true;

	/** Cấu hình thưởng được áp dụng khi sync mở huy hiệu. Bản ghi đã nhận giữ mức thưởng tại thời điểm đó. */
	@Column(name = "reward_coin", nullable = false)
	@ColumnDefault("0")
	@Builder.Default
	private Integer rewardCoin = 0;

	@Column(name = "reward_xp", nullable = false)
	@ColumnDefault("0")
	@Builder.Default
	private Integer rewardXp = 0;

	/** Mã khung avatar hoặc khung thẻ chỉ dùng làm thưởng. Item phải đã công bố và không bán khi chọn làm thưởng. */
	@Column(name = "reward_item_code", length = 64)
	private String rewardItemCode;

	/** Phiên bản dùng để phát hiện hai admin cập nhật cùng huy hiệu. */
	@Version
	@Column(nullable = false)
	@ColumnDefault("0")
	@Builder.Default
	private Long version = 0L;
}
