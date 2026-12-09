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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;

@Entity
@Table(
		name = "pronunciation_lessons",
		uniqueConstraints = @UniqueConstraint(name = "uq_pronunciation_lessons_code", columnNames = "code"),
		indexes = @Index(name = "idx_pron_lessons_unit_sort", columnList = "unit_id, sort_order")
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PronunciationLesson extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "unit_id", nullable = false)
	private PronunciationUnit unit;

	@Column(nullable = false, length = 64)
	private String code;

	@Column(nullable = false, length = 150)
	private String title;

	@Column(name = "target_phonemes_json", nullable = false, columnDefinition = "TEXT")
	private String targetPhonemesJson;

	@Column(name = "tip_vi", nullable = false, columnDefinition = "TEXT")
	private String tipVi;

	@Column(name = "sort_order", nullable = false)
	private Integer sortOrder;
}

