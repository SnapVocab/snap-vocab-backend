package vn.ptit.snapvocab.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

/**
 * Mốc đạt cấp khi XP tích lũy chạm ngưỡng required_exp.
 * Phần thưởng cấp một lần trên đường lên cấp. Sửa cấu hình chỉ ảnh hưởng các lượt đạt sau.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "levels")
public class Level {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Integer id;

	@Column(name = "level_number", nullable = false, unique = true)
	private Integer levelNumber;

	@Column(name = "required_exp", nullable = false)
	private Long requiredExp;

	@Column(length = 100)
	private String title;

	/** English copy, sent when the request asks for {@code Accept-Language: en}; null falls back to the Vietnamese. */
	@Column(name = "title_en", length = 100)
	private String titleEn;

	/** Coin thưởng khi vừa đạt cấp này. */
	@ColumnDefault("0")
	@Column(name = "reward_coin", nullable = false)
	private Integer rewardCoin = 0;

	/** Mã vật phẩm Shop có thể nhận cùng phần thưởng cấp. */
	@Column(name = "reward_item_code", length = 64)
	private String rewardItemCode;

	/** Coin thay thế khi không thể thêm vật phẩm, ví dụ đã sở hữu khung hoặc booster chạm giới hạn. */
	@ColumnDefault("0")
	@Column(name = "reward_item_fallback_coin", nullable = false)
	private Integer rewardItemFallbackCoin = 0;
}
