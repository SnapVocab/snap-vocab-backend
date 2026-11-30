package vn.ptit.snapvocab.share.domain;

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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;
import vn.ptit.snapvocab.vocab.domain.Collection;

/**
 * A share code of a learner's collection ("SV-K7QM-4XPA"). Turning sharing off only deactivates the row; turning it
 * on again creates a new row with a new code, so an old code never comes back. Deleting the collection removes it.
 */
@Entity
@Table(name = "collection_shares",
		uniqueConstraints = @UniqueConstraint(name = "uq_collection_shares_code", columnNames = "code"),
		indexes = @Index(name = "idx_collection_shares_collection", columnList = "collection_id, active"))
@Getter
@Setter
@NoArgsConstructor
public class CollectionShare extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "collection_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private Collection collection;

	/** The 8 code characters without the "SV-" prefix or dashes, e.g. K7QM4XPA. */
	@Column(nullable = false, length = 16)
	private String code;

	/** Whether imports also take the cards' image fields. */
	@Column(name = "include_images", nullable = false)
	private boolean includeImages;

	@Column(nullable = false)
	private boolean active = true;

	@Column(name = "import_count", nullable = false)
	private int importCount;

	@Column(name = "revoked_at")
	private Instant revokedAt;
}
