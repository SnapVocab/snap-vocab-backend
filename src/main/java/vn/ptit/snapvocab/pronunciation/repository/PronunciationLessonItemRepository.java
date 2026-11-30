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
			SELECT DISTINCT LOWER(w.word) AS text, w.id AS wordId,
			       MIN(p.ipa) AS ipa,
			       COALESCE(MIN(tr.translation), '') AS meaningVi
			FROM topic_item_attribute_values tiav
			JOIN topic_item_attribute_groups tiag ON tiag.id = tiav.group_instance_id
			JOIN topic_items ti ON ti.id = tiag.topic_item_id
			JOIN topics t ON t.id = ti.topic_id
			JOIN collections c ON c.id = t.collection_id
			JOIN schema_attributes sa ON sa.id = tiav.schema_attribute_id
			JOIN words w ON w.word = LOWER(TRIM(tiav.value)) AND w.lang_code = 'en'
			JOIN pronunciations p ON p.word_id = w.id AND p.ipa IS NOT NULL AND p.ipa <> ''
			LEFT JOIN translations tr ON tr.word_id = w.id AND tr.lang_code = 'vi'
			WHERE c.type = 'SYSTEM'
			  AND LOWER(sa.name) IN ('word', 'term', 'vocab', 'front')
			  AND p.ipa LIKE CONCAT('%', :phoneme, '%')
			  AND w.word REGEXP '^[a-z]{3,16}$'
			  AND LOWER(w.word) NOT IN (:excluded)
			GROUP BY w.id, w.word
			ORDER BY CHAR_LENGTH(w.word) ASC, w.word ASC
			LIMIT :limit OFFSET :offset
			""", nativeQuery = true)
	List<Object[]> findSystemExpansionWords(
			@Param("phoneme") String phoneme,
			@Param("excluded") Collection<String> excluded,
			@Param("limit") int limit,
			@Param("offset") int offset
	);
}

