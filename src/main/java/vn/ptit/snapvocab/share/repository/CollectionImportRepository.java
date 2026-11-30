package vn.ptit.snapvocab.share.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.share.domain.CollectionImport;

@Repository
public interface CollectionImportRepository extends JpaRepository<CollectionImport, Long> {

	/** Newest first: the copy most likely to still exist. */
	List<CollectionImport> findByUserIdAndSourceCollectionIdOrderByIdDesc(Long userId, Long sourceCollectionId);
}
