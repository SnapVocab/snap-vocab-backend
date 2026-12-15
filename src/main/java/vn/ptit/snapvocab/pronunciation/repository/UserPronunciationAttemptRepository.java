package vn.ptit.snapvocab.pronunciation.repository;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.pronunciation.domain.UserPronunciationAttempt;

@Repository
public interface UserPronunciationAttemptRepository extends JpaRepository<UserPronunciationAttempt, Long> {

	@Query("""
			SELECT COUNT(a) FROM UserPronunciationAttempt a
			WHERE a.user.id = :userId AND a.accuracyScore >= 75.0
			""")
	long countPassedByUserId(@Param("userId") Long userId);

	@Query("""
			SELECT a.lessonItemId, MAX(a.accuracyScore)
			FROM UserPronunciationAttempt a
			WHERE a.user.id = :userId AND a.lessonItemId IS NOT NULL
			GROUP BY a.lessonItemId
			""")
	List<Object[]> findBestScoreByLessonItem(@Param("userId") Long userId);

	@Query("""
			SELECT LOWER(a.referenceText), MAX(a.accuracyScore)
			FROM UserPronunciationAttempt a
			WHERE a.user.id = :userId
			GROUP BY LOWER(a.referenceText)
			""")
	List<Object[]> findBestScoreByText(@Param("userId") Long userId);

	@Query("""
			SELECT LOWER(a.referenceText) FROM UserPronunciationAttempt a
			WHERE a.user.id = :userId AND a.createdAt >= :start AND a.createdAt < :end
			  AND a.accuracyScore >= 50.0
			""")
	List<String> findPracticedTextsToday(
			@Param("userId") Long userId,
			@Param("start") Instant start,
			@Param("end") Instant end
	);

	@Query("""
			SELECT LOWER(a.referenceText), MAX(a.accuracyScore), MIN(a.wordId)
			FROM UserPronunciationAttempt a
			WHERE a.user.id = :userId
			GROUP BY LOWER(a.referenceText)
			HAVING MAX(a.accuracyScore) < 75.0
			ORDER BY MAX(a.accuracyScore) ASC
			""")
	List<Object[]> findWeakReferenceTexts(@Param("userId") Long userId);

	/**
	 * Đi từ lịch FSRS có dấu hiệu hay quên qua thẻ, nhóm giá trị và tên trường thường dùng cho từ chính.
	 * Ghép giá trị đã chuẩn hóa với mục từ tiếng Anh, lấy IPA và nghĩa theo lô. GROUP BY gom các dòng do nhiều bản dịch hoặc định nghĩa.
	 * Ưu tiên từ có tổng forget_count và lapses cao nhất, lấy tối đa mười từ.
	 */
	@Query(value = """
			SELECT LOWER(w.word) AS word, w.id AS wordId,
			       COALESCE(MIN(p.ipa), '') AS ipa,
			       COALESCE(
			           NULLIF(MIN(tr.translation), ''),
			           NULLIF(MIN(CASE WHEN d.definition_lang = 'vi' THEN d.definition END), ''),
			           NULLIF(MIN(d.definition), ''),
			           ''
			       ) AS meaningVi
			FROM fsrs_records fr
			JOIN topic_items ti ON ti.id = fr.topic_item_id
			JOIN topic_item_attribute_groups tiag ON tiag.topic_item_id = ti.id
			JOIN topic_item_attribute_values tiav ON tiav.group_instance_id = tiag.id
			JOIN schema_attributes sa ON sa.id = tiav.schema_attribute_id
			JOIN words w ON w.word = LOWER(TRIM(tiav.value)) AND w.lang_code = 'en'
			LEFT JOIN pronunciations p ON p.word_id = w.id AND p.ipa IS NOT NULL AND p.ipa <> ''
			LEFT JOIN translations tr ON tr.word_id = w.id AND tr.lang_code = 'vi'
			LEFT JOIN word_definitions wd ON wd.word_id = w.id
			LEFT JOIN definitions d ON d.id = wd.definition_id
			WHERE fr.user_id = :userId
			  AND w.deleted_at IS NULL
			  AND (fr.lapses > 0 OR fr.forget_count > 0)
			  AND LOWER(sa.name) IN ('word', 'term', 'vocab', 'front')
			  AND w.word REGEXP '^[a-z ]{2,40}$'
			GROUP BY w.id, w.word
			ORDER BY MAX(fr.forget_count + fr.lapses) DESC
			LIMIT 10
			""", nativeQuery = true)
	List<Object[]> findLeechWordsForUser(@Param("userId") Long userId);

	/**
	 * Lấy tối đa mười mục từ tiếng Anh còn khả dụng mới lưu trong Từ của tôi.
	 * Nối phát âm và bản dịch theo hướng vẫn giữ mục từ thiếu metadata. Ưu tiên bản dịch, rồi định nghĩa tiếng Việt, rồi định nghĩa khác.
	 */
	@Query(value = """
			SELECT LOWER(w.word) AS word, w.id AS wordId,
			       COALESCE(MIN(p.ipa), '') AS ipa,
			       COALESCE(
			           NULLIF(MIN(tr.translation), ''),
			           NULLIF(MIN(CASE WHEN d.definition_lang = 'vi' THEN d.definition END), ''),
			           NULLIF(MIN(d.definition), ''),
			           ''
			       ) AS meaningVi
			FROM user_words uw
			JOIN words w ON w.id = uw.word_id AND w.lang_code = 'en'
			LEFT JOIN pronunciations p ON p.word_id = w.id AND p.ipa IS NOT NULL AND p.ipa <> ''
			LEFT JOIN translations tr ON tr.word_id = w.id AND tr.lang_code = 'vi'
			LEFT JOIN word_definitions wd ON wd.word_id = w.id
			LEFT JOIN definitions d ON d.id = wd.definition_id
			WHERE uw.user_id = :userId
			  AND w.deleted_at IS NULL
			  AND w.word REGEXP '^[a-z ]{2,40}$'
			GROUP BY uw.id, w.id, w.word
			ORDER BY uw.created_at DESC, uw.id DESC
			LIMIT 10
			""", nativeQuery = true)
	List<Object[]> findRecentMyWordsForUser(@Param("userId") Long userId);

	/**
	 * Tra IPA và nghĩa cho danh sách từ tiếng Anh còn khả dụng.
	 * Gom theo mục từ để tránh trả nhiều dòng khi có nhiều phát âm hoặc định nghĩa. Dùng cùng thứ tự ưu tiên nghĩa với các nguồn gợi ý khác.
	 */
	@Query(value = """
			SELECT w.id AS wordId, LOWER(w.word) AS word,
			       COALESCE(MIN(p.ipa), '') AS ipa,
			       COALESCE(
			           NULLIF(MIN(tr.translation), ''),
			           NULLIF(MIN(CASE WHEN d.definition_lang = 'vi' THEN d.definition END), ''),
			           NULLIF(MIN(d.definition), ''),
			           ''
			       ) AS meaningVi
			FROM words w
			LEFT JOIN pronunciations p ON p.word_id = w.id AND p.ipa IS NOT NULL AND p.ipa <> ''
			LEFT JOIN translations tr ON tr.word_id = w.id AND tr.lang_code = 'vi'
			LEFT JOIN word_definitions wd ON wd.word_id = w.id
			LEFT JOIN definitions d ON d.id = wd.definition_id
			WHERE w.deleted_at IS NULL AND w.lang_code = 'en' AND w.word IN (:words)
			GROUP BY w.id, w.word
			""", nativeQuery = true)
	List<Object[]> findDictionaryMetaByWords(@Param("words") List<String> words);
}

