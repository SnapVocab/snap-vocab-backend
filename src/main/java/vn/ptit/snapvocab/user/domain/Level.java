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
 * A level milestone: reached once {@code users.exp >= required_exp}. The reward is paid once per learner on the way
 * up (see LevelUpService); editing a row changes what later level-ups pay, never what was already paid.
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

	/** Coin paid on reaching this level. */
	@ColumnDefault("0")
	@Column(name = "reward_coin", nullable = false)
	private Integer rewardCoin = 0;

	/** Optional Shop item ({@code shop_items.code}) granted on reaching this level. */
	@Column(name = "reward_item_code", length = 64)
	private String rewardItemCode;

	/** Coin paid instead of the item when it cannot be granted (a frame already owned, a booster at its cap). */
	@ColumnDefault("0")
	@Column(name = "reward_item_fallback_coin", nullable = false)
	private Integer rewardItemFallbackCoin = 0;
}
