package vn.ptit.snapvocab.share.repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.share.domain.CollectionShare;

@Repository
public interface CollectionShareRepository extends JpaRepository<CollectionShare, Long> {

	Optional<CollectionShare> findFirstByCollectionIdAndActiveTrue(Long collectionId);

	@Query("SELECT s FROM CollectionShare s JOIN FETCH s.collection c LEFT JOIN FETCH c.owner WHERE s.code = :code AND s.active = true")
	Optional<CollectionShare> findActiveByCode(@Param("code") String code);

	boolean existsByCode(String code);

	@Modifying
	@Query("UPDATE CollectionShare s SET s.importCount = s.importCount + 1 WHERE s.id = :id")
	void incrementImportCount(@Param("id") Long id);

	/** Khóa bản ghi chia sẻ để hai lượt nhập cùng mã từ một thao tác gửi lại không tạo hai bản sao. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT s FROM CollectionShare s WHERE s.id = :id")
	Optional<CollectionShare> findForUpdate(@Param("id") Long id);
}
