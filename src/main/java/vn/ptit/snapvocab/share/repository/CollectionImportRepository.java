package vn.ptit.snapvocab.share.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.share.domain.CollectionImport;

@Repository
public interface CollectionImportRepository extends JpaRepository<CollectionImport, Long> {

	/** Đọc lượt nhập mới nhất trước vì thường đó là bản sao còn tồn tại. */
	List<CollectionImport> findByUserIdAndSourceCollectionIdOrderByIdDesc(Long userId, Long sourceCollectionId);
}
