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
 * Mã chia sẻ của một bộ từ, ví dụ SV-K7QM-4XPA. Tắt chia sẻ chỉ vô hiệu mã cũ.
 * Bật lại tạo dòng và mã mới. Khi xóa bộ từ, cấu hình chia sẻ cũng được gỡ.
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

	/** Lưu tám ký tự của mã bỏ tiền tố và dấu nối, ví dụ K7QM4XPA. */
	@Column(nullable = false, length = 16)
	private String code;

	/** Quy định có sao chép các trường ảnh của thẻ khi nhập mã hay không. */
	@Column(name = "include_images", nullable = false)
	private boolean includeImages;

	@Column(nullable = false)
	private boolean active = true;

	@Column(name = "import_count", nullable = false)
	private int importCount;

	@Column(name = "revoked_at")
	private Instant revokedAt;
}
