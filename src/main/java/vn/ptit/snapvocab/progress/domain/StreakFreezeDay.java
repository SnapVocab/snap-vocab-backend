package vn.ptit.snapvocab.progress.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.user.domain.User;

/** Một ngày bỏ học đã được bù bằng một lượt giữ streak. Dòng này là biên nhận đã tiêu lượt. */
@Entity
@Table(
		name = "streak_freeze_days",
		uniqueConstraints = @UniqueConstraint(name = "uq_streak_freeze_day", columnNames = {"user_id", "frozen_date"}),
		indexes = @Index(name = "idx_streak_freeze_date", columnList = "frozen_date")
)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StreakFreezeDay {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** Ngày học theo giờ Việt Nam mà chuỗi được giữ. */
	@Column(name = "frozen_date", nullable = false)
	private LocalDate frozenDate;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "shop_item_id", nullable = false)
	private ShopItem shopItem;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}
}
