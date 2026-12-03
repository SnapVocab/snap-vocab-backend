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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.user.domain.User;

@Entity
@Table(
		name = "user_pronunciation_attempts",
		indexes = {
				@Index(name = "idx_upa_user_created", columnList = "user_id, created_at"),
				@Index(name = "idx_upa_user_item", columnList = "user_id, lesson_item_id"),
				@Index(name = "idx_upa_user_word", columnList = "user_id, word_id"),
				@Index(name = "idx_upa_user_score", columnList = "user_id, accuracy_score")
		}
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserPronunciationAttempt {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "word_id")
	private Long wordId;

	@Column(name = "lesson_item_id")
	private Long lessonItemId;

	@Column(name = "reference_text", nullable = false, length = 255)
	private String referenceText;

	@Builder.Default
	@Column(name = "accuracy_score", nullable = false)
	private Double accuracyScore = 0.0;

	@Builder.Default
	@Column(name = "fluency_score", nullable = false)
	private Double fluencyScore = 0.0;

	@Builder.Default
	@Column(name = "completeness_score", nullable = false)
	private Double completenessScore = 0.0;

	@Builder.Default
	@Column(name = "pron_score", nullable = false)
	private Double pronScore = 0.0;

	@Builder.Default
	@Column(name = "error_type", nullable = false, length = 40)
	private String errorType = "None";

	@Column(name = "phonemes_json", columnDefinition = "LONGTEXT")
	private String phonemesJson;

	@Builder.Default
	@Column(name = "xp_awarded", nullable = false)
	private Integer xpAwarded = 0;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@PrePersist
	void prePersist() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}
}

