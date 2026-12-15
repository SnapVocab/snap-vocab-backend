package vn.ptit.snapvocab.pronunciation.repository;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLessonItem;

@Repository
public interface PronunciationLessonItemRepository extends JpaRepository<PronunciationLessonItem, Long> {

	List<PronunciationLessonItem> findByLessonIdOrderBySortOrderAscIdAsc(Long lessonId);

	@Query("SELECT i.lesson.id, COUNT(i) FROM PronunciationLessonItem i GROUP BY i.lesson.id")
	List<Object[]> countGroupByLessonId();

	/**
	 * Dò có ít nhất một từ dùng được từ từ điển tiếng Anh ngoài danh sách đã chọn.
	 * Giữ từ chưa xóa, dài 4–14 chữ cái, có nguyên âm và IPA chứa âm vị đích.
	 * Từ phải có bản dịch tiếng Việt hoặc định nghĩa hữu ích. LIMIT 1 để chỉ kiểm tra tồn tại.
	 */
	@Query(value = """
			SELECT 1
			FROM words w
			WHERE w.lang_code = 'en'
			  AND w.deleted_at IS NULL
			  AND w.word REGEXP '^[a-z]{4,14}$'
			  AND w.word REGEXP '[aeiouy]'
			  AND w.word NOT IN (:excluded)
			  AND (
			      SELECT 1 FROM pronunciations p
			      WHERE p.word_id = w.id
			        AND p.ipa IS NOT NULL AND p.ipa <> ''
			        AND p.ipa LIKE CONCAT('%', :phoneme, '%')
			      LIMIT 1
			  ) IS NOT NULL
			  AND (
			      (SELECT 1 FROM translations tr
			       WHERE tr.word_id = w.id AND tr.lang_code = 'vi'
			         AND tr.translation IS NOT NULL AND tr.translation <> ''
			       LIMIT 1) IS NOT NULL
			      OR (SELECT 1 FROM word_definitions wd
			          JOIN definitions d ON d.id = wd.definition_id
			          WHERE wd.word_id = w.id
			            AND d.definition IS NOT NULL AND d.definition <> ''
			            AND d.definition NOT LIKE 'Viết tắt%'
			            AND d.definition NOT LIKE 'Từ viết tắt%'
			            AND d.definition NOT LIKE 'Số nhiều của%'
			            AND d.definition NOT LIKE 'Dạng %'
			          LIMIT 1) IS NOT NULL
			  )
			LIMIT 1
			""", nativeQuery = true)
	List<Integer> existsDictionaryExpansionWord(
			@Param("phoneme") String phoneme,
			@Param("excluded") Collection<String> excluded
	);

	/**
	 * Lấy từ mở rộng theo cùng tiêu chí của phép kiểm tra tồn tại rồi phân trang theo thứ tự chữ cái.
	 * Truy vấn con IPA chọn một cách phát âm có âm vị đang luyện.
	 * COALESCE ưu tiên bản dịch tiếng Việt, định nghĩa tiếng Việt rồi định nghĩa có nội dung bằng ngôn ngữ khác.
	 * Các mẫu viết tắt và biến thể hình thái bị loại khi dùng định nghĩa.
	 */
	@Query(value = """
			SELECT LOWER(w.word) AS text, w.id AS wordId,
			       (SELECT p.ipa FROM pronunciations p
			        WHERE p.word_id = w.id
			          AND p.ipa IS NOT NULL AND p.ipa <> ''
			          AND p.ipa LIKE CONCAT('%', :phoneme, '%')
			        LIMIT 1) AS ipa,
			       COALESCE(
			           NULLIF((SELECT tr.translation FROM translations tr
			                   WHERE tr.word_id = w.id AND tr.lang_code = 'vi'
			                   LIMIT 1), ''),
			           NULLIF((SELECT d.definition FROM word_definitions wd
			                   JOIN definitions d ON d.id = wd.definition_id
			                   WHERE wd.word_id = w.id AND d.definition_lang = 'vi'
			                     AND d.definition IS NOT NULL AND d.definition <> ''
			                     AND d.definition NOT LIKE 'Viết tắt%'
			                     AND d.definition NOT LIKE 'Từ viết tắt%'
			                     AND d.definition NOT LIKE 'Số nhiều của%'
			                     AND d.definition NOT LIKE 'Dạng %'
			                   LIMIT 1), ''),
			           NULLIF((SELECT d.definition FROM word_definitions wd
			                   JOIN definitions d ON d.id = wd.definition_id
			                   WHERE wd.word_id = w.id
			                     AND d.definition IS NOT NULL AND d.definition <> ''
			                     AND d.definition NOT LIKE 'Viết tắt%'
			                     AND d.definition NOT LIKE 'Từ viết tắt%'
			                     AND d.definition NOT LIKE 'Số nhiều của%'
			                     AND d.definition NOT LIKE 'Dạng %'
			                   LIMIT 1), ''),
			           ''
			       ) AS meaningVi
			FROM words w
			WHERE w.lang_code = 'en'
			  AND w.deleted_at IS NULL
			  AND w.word REGEXP '^[a-z]{4,14}$'
			  AND w.word REGEXP '[aeiouy]'
			  AND w.word NOT IN (:excluded)
			  AND (
			      SELECT 1 FROM pronunciations p
			      WHERE p.word_id = w.id
			        AND p.ipa IS NOT NULL AND p.ipa <> ''
			        AND p.ipa LIKE CONCAT('%', :phoneme, '%')
			      LIMIT 1
			  ) IS NOT NULL
			  AND (
			      (SELECT 1 FROM translations tr
			       WHERE tr.word_id = w.id AND tr.lang_code = 'vi'
			         AND tr.translation IS NOT NULL AND tr.translation <> ''
			       LIMIT 1) IS NOT NULL
			      OR (SELECT 1 FROM word_definitions wd
			          JOIN definitions d ON d.id = wd.definition_id
			          WHERE wd.word_id = w.id
			            AND d.definition IS NOT NULL AND d.definition <> ''
			            AND d.definition NOT LIKE 'Viết tắt%'
			            AND d.definition NOT LIKE 'Từ viết tắt%'
			            AND d.definition NOT LIKE 'Số nhiều của%'
			            AND d.definition NOT LIKE 'Dạng %'
			          LIMIT 1) IS NOT NULL
			  )
			ORDER BY w.word ASC
			LIMIT :limit OFFSET :offset
			""", nativeQuery = true)
	List<Object[]> findDictionaryExpansionWords(
			@Param("phoneme") String phoneme,
			@Param("excluded") Collection<String> excluded,
			@Param("limit") int limit,
			@Param("offset") int offset
	);
}

