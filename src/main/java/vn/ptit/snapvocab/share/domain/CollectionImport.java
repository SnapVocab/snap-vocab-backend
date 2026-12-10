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
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Lịch sử một lượt nhập bộ từ. Giữ ID nguồn và bản sao mà không ràng buộc khóa ngoại để hai bên có thể xóa bộ.
 * Nếu người nhận xóa bản sao, lượt nhập mới được phép.
 */
@Entity
@Table(name = "collection_imports",
		indexes = @Index(name = "idx_collection_imports_user_source", columnList = "user_id, source_collection_id"))
@Getter
@Setter
@NoArgsConstructor
public class CollectionImport extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private User user;

	@Column(name = "share_id", nullable = false)
	private Long shareId;

	@Column(name = "source_collection_id", nullable = false)
	private Long sourceCollectionId;

	@Column(name = "imported_collection_id", nullable = false)
	private Long importedCollectionId;
}
