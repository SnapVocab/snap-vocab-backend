package vn.ptit.snapvocab.shop.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.ptit.snapvocab.shop.domain.CoinTransaction;

/** Sổ giao dịch chỉ thêm dòng mới hoặc đọc lại, giữ lịch sử đầy đủ. */
public interface CoinTransactionRepository extends Repository<CoinTransaction, Long> {

	CoinTransaction save(CoinTransaction transaction);

	Optional<CoinTransaction> findByEventKey(String eventKey);

	/** Đọc mới nhất trước. cursor là ID cuối của trang trước và được loại khỏi trang tiếp theo. Trang đầu để rỗng. */
	@Query("SELECT t FROM CoinTransaction t WHERE t.user.id = :userId AND (:cursor IS NULL OR t.id < :cursor) "
			+ "ORDER BY t.id DESC")
	List<CoinTransaction> findPage(@Param("userId") Long userId, @Param("cursor") Long cursor, Pageable pageable);
}
