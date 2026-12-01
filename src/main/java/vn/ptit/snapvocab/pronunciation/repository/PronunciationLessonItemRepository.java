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
			SELECT LOWER(w.word) AS text, w.id AS wordId,
			       MIN(p.ipa) AS ipa,
			       COALESCE(
			           NULLIF(MIN(tr.translation), ''),
			           NULLIF(MIN(CASE WHEN d.definition_lang = 'vi' THEN d.definition END), ''),
			           NULLIF(MIN(d.definition), ''),
			           ''
			       ) AS meaningVi
			FROM words w
			JOIN pronunciations p ON p.word_id = w.id AND p.ipa IS NOT NULL AND p.ipa <> ''
			LEFT JOIN translations tr ON tr.word_id = w.id AND tr.lang_code = 'vi'
			LEFT JOIN word_definitions wd ON wd.word_id = w.id
			LEFT JOIN definitions d ON d.id = wd.definition_id
			WHERE w.deleted_at IS NULL
			  AND w.lang_code = 'en'
			  AND p.ipa LIKE CONCAT('%', :phoneme, '%')
			  AND w.word REGEXP '^[a-z]{4,14}$'
			  AND w.word REGEXP '[aeiouy]'
			  AND LOWER(w.word) NOT IN (:excluded)
			GROUP BY w.id, w.word
			HAVING meaningVi <> ''
			  AND meaningVi NOT LIKE 'Viết tắt%'
			  AND meaningVi NOT LIKE 'Từ viết tắt%'
			ORDER BY CASE WHEN MIN(tr.translation) IS NOT NULL AND MIN(tr.translation) <> '' THEN 0 ELSE 1 END,
			         CHAR_LENGTH(w.word) ASC,
			         w.word ASC
			LIMIT :limit OFFSET :offset
			""", nativeQuery = true)
	List<Object[]> findDictionaryExpansionWords(
			@Param("phoneme") String phoneme,
			@Param("excluded") Collection<String> excluded,
			@Param("limit") int limit,
			@Param("offset") int offset
	);
}

