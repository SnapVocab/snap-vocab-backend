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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;

@Entity
@Table(
		name = "pronunciation_lesson_items",
		indexes = {
				@Index(name = "idx_pron_items_lesson_sort", columnList = "lesson_id, sort_order"),
				@Index(name = "idx_pron_items_word", columnList = "word_id")
		}
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PronunciationLessonItem extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "lesson_id", nullable = false)
	private PronunciationLesson lesson;

	@Column(nullable = false, length = 255)
	private String text;

	@Column(nullable = false, length = 255)
	private String ipa;

	@Column(name = "meaning_vi", nullable = false, length = 255)
	private String meaningVi;

	@Column(name = "item_type", nullable = false, length = 20)
	private String itemType;

	@Column(name = "word_id")
	private Long wordId;

	@Column(name = "sort_order", nullable = false)
	private Integer sortOrder;
}

