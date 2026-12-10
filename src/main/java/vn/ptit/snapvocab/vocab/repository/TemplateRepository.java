package vn.ptit.snapvocab.vocab.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.vocab.domain.Template;

@Repository
public interface TemplateRepository extends JpaRepository<Template, Long> {

	List<Template> findBySchemaId(Long schemaId);

	/** Lấy mẫu có mã TPL_ mà người học tự tạo trên schema của họ, mới sửa trước. */
	@Query("""
			SELECT t FROM Template t
			WHERE t.schema.user.id = :userId AND t.schema.isSystem = false AND t.code LIKE 'TPL!_%' ESCAPE '!'
			ORDER BY t.updatedAt DESC, t.id DESC
			""")
	List<Template> findLibraryTemplates(@Param("userId") Long userId);

	Optional<Template> findBySchemaIdAndIsDefaultTrue(Long schemaId);

	Optional<Template> findBySchemaIdAndCode(Long schemaId, String code);

	/** Sửa phần tử không nhất thiết làm entity template được đánh dấu bẩn, nên cập nhật thời điểm riêng. */
	@Modifying
	@Query("UPDATE Template t SET t.updatedAt = :now WHERE t.id = :id")
	void touch(@Param("id") Long id, @Param("now") Instant now);
}

