package vn.ptit.snapvocab.pronunciation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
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
		name = "pronunciation_units",
		uniqueConstraints = @UniqueConstraint(name = "uq_pronunciation_units_code", columnNames = "code"),
		indexes = @Index(name = "idx_pron_units_sort", columnList = "sort_order")
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PronunciationUnit extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 64)
	private String code;

	@Column(nullable = false, length = 120)
	private String title;

	@Column(nullable = false, length = 500)
	private String description;

	@Column(name = "sort_order", nullable = false)
	private Integer sortOrder;
}

