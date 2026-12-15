package vn.ptit.snapvocab.mission.repository;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.mission.domain.MissionTemplate;

@Repository
public interface MissionTemplateRepository extends JpaRepository<MissionTemplate, Long> {

	/** Giữ thứ tự ứng viên theo ID. Phần chọn mẫu theo trọng số mới dùng ngẫu nhiên. */
	List<MissionTemplate> findByActiveTrueOrderById();

	Optional<MissionTemplate> findByCode(String code);

	List<MissionTemplate> findAllByOrderById();

	/**
	 * Khóa danh mục trước khi admin sửa và kiểm tra đủ mẫu. Nên là lần đọc mẫu đầu tiên trong transaction để tránh dùng entity cũ.
	 * Khi bảng trống, các lượt tạo đầu tiên có thể tranh khóa khoảng trống. Mẫu mới ở trạng thái tắt và lượt lỗi rollback.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from MissionTemplate t order by t.id")
	List<MissionTemplate> lockCatalog();
}
