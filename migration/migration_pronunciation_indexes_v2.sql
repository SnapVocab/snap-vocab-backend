-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION SCRIPT: PRONUNCIATION INDEXES — v2
-- ============================================================================
-- Adds composite indexes on `words` and `translations` so pronunciation lesson
-- checks and dictionary expansion queries traverse (lang_code, deleted_at, word)
-- in index order without full-table scans or filesort.
-- Safe & idempotent on MariaDB / MySQL 8.
-- ============================================================================

DROP PROCEDURE IF EXISTS `pron_v2_add_indexes`;

DELIMITER //
CREATE PROCEDURE `pron_v2_add_indexes`()
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'words'
          AND INDEX_NAME = 'idx_words_lang_del_word'
    ) THEN
        ALTER TABLE `words`
            ADD INDEX `idx_words_lang_del_word` (`lang_code`, `deleted_at`, `word`);
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'translations'
          AND INDEX_NAME = 'idx_translations_word_lang'
    ) THEN
        ALTER TABLE `translations`
            ADD INDEX `idx_translations_word_lang` (`word_id`, `lang_code`);
    END IF;
END//
DELIMITER ;

CALL `pron_v2_add_indexes`();
DROP PROCEDURE IF EXISTS `pron_v2_add_indexes`;

