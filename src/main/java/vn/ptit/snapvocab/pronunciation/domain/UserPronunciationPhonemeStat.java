package vn.ptit.snapvocab.pronunciation.domain;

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
import vn.ptit.snapvocab.user.domain.User;

@Entity
@Table(
		name = "user_phoneme_stats",
		uniqueConstraints = @UniqueConstraint(name = "uq_user_phoneme_stats", columnNames = {"user_id", "phoneme"}),
		indexes = @Index(name = "idx_ups_user_avg", columnList = "user_id, avg_score")
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserPronunciationPhonemeStat {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(nullable = false, length = 32)
	private String phoneme;

	@Builder.Default
	@Column(name = "avg_score", nullable = false)
	private Double avgScore = 0.0;

	@Builder.Default
	@Column(name = "attempts_count", nullable = false)
	private Integer attemptsCount = 0;

	@Column(name = "last_practiced_at", nullable = false)
	private Instant lastPracticedAt;
}

