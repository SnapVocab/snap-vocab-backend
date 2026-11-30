-- ============================================================================
-- O-1 (WI-06) step 1: export the scan-label meaning review sheet. READ ONLY (SELECT only).
-- ============================================================================
-- One row per scan label seen since @since, most scanned first: how the backend finds its word
-- (ScanResultAssembler.findWord: exact label, then headword) and the meaning the app shows
-- (SnapVocab translationFor: first Vietnamese translation, else first Vietnamese definition, both by id).
--
-- Run against a LOCAL clone only, then hand the TSV to two reviewers:
--   mysql -h 127.0.0.1 -u root -p -B -e "SET @since = NOW() - INTERVAL 30 DAY; SOURCE ops/dictionary/export-scan-meaning-review.sql;" snapvocab > review.tsv
--
-- Reviewers fill the last seven columns (see build-meaning-migration.py):
--   action          SET_TRANSLATION | ADD_WORD | SKIP
--   word            SET_TRANSLATION: the existing English word to give a short translation (exact match only;
--                   a headword match like "monitor" for "computer monitor" is fixed with ADD_WORD instead,
--                   so other lookups of "monitor" keep their meaning). ADD_WORD: the new English word (the label).
--   translation_vi  the short Vietnamese meaning the scan card should show
--   definition_vi   ADD_WORD only, required: every word carries a Vietnamese definition
--   reviewer_1, reviewer_2  two different people (DB-01e); rows without both are not migrated
--   note
-- ============================================================================

SET @since = COALESCE(@since, NOW() - INTERVAL 30 DAY);

SELECT l.label, l.headword, l.scans, l.learners,
       CASE WHEN l.exact_id IS NOT NULL THEN 'EXACT' WHEN l.head_id IS NOT NULL THEN 'HEADWORD' ELSE 'NONE' END AS match_path,
       w.word AS matched_word,
       COALESCE(
           (SELECT t.translation FROM translations t WHERE t.word_id = w.id AND t.lang_code = 'vi' ORDER BY t.id LIMIT 1),
           (SELECT d.definition FROM word_definitions wd JOIN definitions d ON d.id = wd.definition_id
             WHERE wd.word_id = w.id AND d.definition_lang = 'vi' ORDER BY wd.id LIMIT 1)) AS shown_meaning,
       (SELECT GROUP_CONCAT(LEFT(d.definition, 80) ORDER BY wd.id SEPARATOR ' | ')
          FROM word_definitions wd JOIN definitions d ON d.id = wd.definition_id
         WHERE wd.word_id = w.id AND d.definition_lang = 'vi') AS vi_definitions,
       '' AS action, '' AS word, '' AS translation_vi, '' AS definition_vi, '' AS reviewer_1, '' AS reviewer_2, '' AS note
FROM (
    SELECT s.label, s.headword, s.scans, s.learners,
           (SELECT MIN(e.id) FROM words e WHERE e.word = s.label AND e.lang_code = 'en') AS exact_id,
           (SELECT MIN(h.id) FROM words h WHERE h.word = s.headword AND h.lang_code = 'en') AS head_id
    FROM (
        SELECT label, MAX(headword) AS headword, COUNT(*) AS scans, COUNT(DISTINCT user_id) AS learners
        FROM scan_detections
        WHERE created_at >= @since
        GROUP BY label
    ) s
) l
LEFT JOIN words w ON w.id = COALESCE(l.exact_id, l.head_id)
ORDER BY l.scans DESC, l.label;
