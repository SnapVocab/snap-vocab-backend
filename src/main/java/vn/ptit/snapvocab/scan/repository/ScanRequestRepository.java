package vn.ptit.snapvocab.scan.repository;


import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.scan.domain.ScanRequest;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;

@Repository
public interface ScanRequestRepository extends JpaRepository<ScanRequest, String> {

	/** Đếm job theo user, các trạng thái cần tính và mốc bắt đầu khoảng thời gian. */
	@Query("""
			SELECT COUNT(s) FROM ScanRequest s
			WHERE s.user.id = :userId AND s.status IN :statuses AND s.createdAt >= :since
			""")
	long countUsedSince(@Param("userId") Long userId, @Param("statuses") Collection<ScanStatus> statuses,
			@Param("since") Instant since);

	Optional<ScanRequest> findByIdAndUser_Id(String id, Long userId);

	/** Đọc lịch sử scan của người gọi, mới nhất trước. */
	Page<ScanRequest> findByUser_IdOrderByCreatedAtDesc(Long userId, Pageable pageable);

	List<ScanRequest> findByStatusIn(Collection<ScanStatus> statuses);

	List<ScanRequest> findByStatusAndCreatedAtBefore(ScanStatus status, Instant cutoff);

	List<ScanRequest> findByStatusAndStartedAtBefore(ScanStatus status, Instant cutoff);

	/**
	 * Tìm tối đa 500 job DONE chưa có dòng scan_detections để bổ sung thống kê cũ.
	 * Cursor gồm created_at và ID. Ví dụ hai job có cùng created_at thì afterId phân biệt job đã đọc với job kế tiếp.
	 * Job không có nhãn vẫn được đi qua một lần nhờ cursor, dù bước bổ sung không tạo dòng thống kê cho nó.
	 */
	@Query(value = """
			SELECT s.* FROM scan_requests s
			WHERE s.status = 'DONE'
			  AND (s.created_at > :afterCreated OR (s.created_at = :afterCreated AND s.id > :afterId))
			  AND NOT EXISTS (SELECT 1 FROM scan_detections d WHERE d.scan_request_id = s.id)
			ORDER BY s.created_at, s.id
			LIMIT 500
			""", nativeQuery = true)
	List<ScanRequest> findDoneWithoutDetections(@Param("afterCreated") Instant afterCreated,
			@Param("afterId") String afterId);
}

