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

