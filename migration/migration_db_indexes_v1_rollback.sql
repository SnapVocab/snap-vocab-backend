-- ============================================================================
-- SNAPVOCAB DATABASE ROLLBACK SCRIPT: DATABASE INDEX OPTIMIZATION — v1
-- ============================================================================
-- Restores the 11 dropped redundant/duplicate dictionary indexes and drops
-- the 18 P0/P1 indexes added by migration_db_indexes_v1.sql.
-- Safe & idempotent on MariaDB 10.11 / MySQL 8.
-- ============================================================================

DROP PROCEDURE IF EXISTS `db_indexes_v1_rollback`;

DELIMITER //
CREATE PROCEDURE `db_indexes_v1_rollback`()
BEGIN
    -- ------------------------------------------------------------------------
    -- Restore 11 dropped indexes
    -- ------------------------------------------------------------------------

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciation_unique'
    ) THEN
        ALTER TABLE `pronunciations` ADD UNIQUE INDEX `idx_pronunciation_unique` (`word_id`, `ipa`, `region`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciation_word_id'
    ) THEN
        ALTER TABLE `pronunciations` ADD INDEX `idx_pronunciation_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciations_word_id'
    ) THEN
        ALTER TABLE `pronunciations` ADD INDEX `idx_pronunciations_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definition_definition_id'
    ) THEN
        ALTER TABLE `word_definitions` ADD INDEX `idx_word_definition_definition_id` (`definition_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definition_word_id'
    ) THEN
        ALTER TABLE `word_definitions` ADD INDEX `idx_word_definition_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'words' AND INDEX_NAME = 'idx_word_en'
    ) THEN
        ALTER TABLE `words` ADD INDEX `idx_word_en` (`word`, `lang_code`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relation_unique'
    ) THEN
        ALTER TABLE `word_relations` ADD UNIQUE INDEX `idx_word_relation_unique` (`word_id`, `related_word`, `relation_type`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relation_word_id'
    ) THEN
        ALTER TABLE `word_relations` ADD INDEX `idx_word_relation_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relations_word_id'
    ) THEN
        ALTER TABLE `word_relations` ADD INDEX `idx_word_relations_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translation_word_id'
    ) THEN
        ALTER TABLE `translations` ADD INDEX `idx_translation_word_id` (`word_id`);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translations_word_id'
    ) THEN
        ALTER TABLE `translations` ADD INDEX `idx_translations_word_id` (`word_id`);
    END IF;

    -- ------------------------------------------------------------------------
    -- Drop 18 added P0 & P1 indexes
    -- ------------------------------------------------------------------------

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quiz_questions' AND INDEX_NAME = 'idx_quiz_questions_topic_item'
    ) THEN
        ALTER TABLE `quiz_questions` DROP INDEX `idx_quiz_questions_topic_item`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fsrs_records' AND INDEX_NAME = 'idx_fsrs_user_state_stability'
    ) THEN
        ALTER TABLE `fsrs_records` DROP INDEX `idx_fsrs_user_state_stability`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fsrs_records' AND INDEX_NAME = 'idx_fsrs_user_created'
    ) THEN
        ALTER TABLE `fsrs_records` DROP INDEX `idx_fsrs_user_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_daily_cards' AND INDEX_NAME = 'idx_sdc_user_date'
    ) THEN
        ALTER TABLE `study_daily_cards` DROP INDEX `idx_sdc_user_date`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_words' AND INDEX_NAME = 'idx_user_words_user_created'
    ) THEN
        ALTER TABLE `user_words` DROP INDEX `idx_user_words_user_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'learning_events' AND INDEX_NAME = 'idx_learning_events_user_type_created'
    ) THEN
        ALTER TABLE `learning_events` DROP INDEX `idx_learning_events_user_type_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'topics' AND INDEX_NAME = 'idx_topics_coll_parent_hidden'
    ) THEN
        ALTER TABLE `topics` DROP INDEX `idx_topics_coll_parent_hidden`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_topic'
    ) THEN
        ALTER TABLE `quizzes` DROP INDEX `idx_quizzes_topic`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_user_status_completed'
    ) THEN
        ALTER TABLE `quizzes` DROP INDEX `idx_quizzes_user_status_completed`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_created'
    ) THEN
        ALTER TABLE `quizzes` DROP INDEX `idx_quizzes_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'scan_requests' AND INDEX_NAME = 'idx_scan_requests_status_created'
    ) THEN
        ALTER TABLE `scan_requests` DROP INDEX `idx_scan_requests_status_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_notifications' AND INDEX_NAME = 'idx_un_notif_read'
    ) THEN
        ALTER TABLE `user_notifications` DROP INDEX `idx_un_notif_read`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notifications' AND INDEX_NAME = 'idx_notifications_type_created'
    ) THEN
        ALTER TABLE `notifications` DROP INDEX `idx_notifications_type_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'collections' AND INDEX_NAME = 'idx_collections_type'
    ) THEN
        ALTER TABLE `collections` DROP INDEX `idx_collections_type`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_pronunciation_attempts' AND INDEX_NAME = 'idx_upa_user_score'
    ) THEN
        ALTER TABLE `user_pronunciation_attempts` DROP INDEX `idx_upa_user_score`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_badges' AND INDEX_NAME = 'idx_user_badges_user_seen'
    ) THEN
        ALTER TABLE `user_badges` DROP INDEX `idx_user_badges_user_seen`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND INDEX_NAME = 'idx_coin_transactions_created'
    ) THEN
        ALTER TABLE `coin_transactions` DROP INDEX `idx_coin_transactions_created`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'streak_freeze_days' AND INDEX_NAME = 'idx_streak_freeze_date'
    ) THEN
        ALTER TABLE `streak_freeze_days` DROP INDEX `idx_streak_freeze_date`;
    END IF;
END//
DELIMITER ;

CALL `db_indexes_v1_rollback`();
DROP PROCEDURE IF EXISTS `db_indexes_v1_rollback`;

