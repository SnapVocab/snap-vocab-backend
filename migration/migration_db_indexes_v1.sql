-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION SCRIPT: DATABASE INDEX OPTIMIZATION — v1
-- ============================================================================
-- 1. Drops 11 redundant/duplicate indexes on dictionary tables (~159 MB freed)
--    only when their covering replacement index is confirmed present.
-- 2. Adds 18 missing P0 & P1 indexes across hot application, SRS, quiz,
--    scan, notification, badge, pronunciation, and wallet/analytics queries.
-- Safe & idempotent on MariaDB 10.11 / MySQL 8.
-- ============================================================================

DROP PROCEDURE IF EXISTS `db_indexes_v1_apply`;

DELIMITER //
CREATE PROCEDURE `db_indexes_v1_apply`()
BEGIN
    -- ------------------------------------------------------------------------
    -- PART A: Ensure covering index exists & drop 11 redundant/duplicate indexes
    -- ------------------------------------------------------------------------

    -- pronunciations (covered by idx_pronunciations_unique(word_id, ipa, region))
    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciations_unique'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciation_unique'
        ) THEN
            ALTER TABLE `pronunciations` DROP INDEX `idx_pronunciation_unique`;
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciation_word_id'
        ) THEN
            ALTER TABLE `pronunciations` DROP INDEX `idx_pronunciation_word_id`;
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'pronunciations' AND INDEX_NAME = 'idx_pronunciations_word_id'
        ) THEN
            ALTER TABLE `pronunciations` DROP INDEX `idx_pronunciations_word_id`;
        END IF;
    END IF;

    -- word_definitions (duplicate singular-named indexes from pre-plural migration)
    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definitions_definition_id'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definition_definition_id'
    ) THEN
        ALTER TABLE `word_definitions` DROP INDEX `idx_word_definition_definition_id`;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definitions_word_id'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_definitions' AND INDEX_NAME = 'idx_word_definition_word_id'
    ) THEN
        ALTER TABLE `word_definitions` DROP INDEX `idx_word_definition_word_id`;
    END IF;

    -- words (duplicate singular-named idx_word_en covered by idx_words_en)
    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'words' AND INDEX_NAME = 'idx_words_en'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'words' AND INDEX_NAME = 'idx_word_en'
    ) THEN
        ALTER TABLE `words` DROP INDEX `idx_word_en`;
    END IF;

    -- word_relations (covered by idx_word_relations_unique(word_id, related_word, relation_type))
    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relations_unique'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relation_unique'
        ) THEN
            ALTER TABLE `word_relations` DROP INDEX `idx_word_relation_unique`;
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relation_word_id'
        ) THEN
            ALTER TABLE `word_relations` DROP INDEX `idx_word_relation_word_id`;
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'word_relations' AND INDEX_NAME = 'idx_word_relations_word_id'
        ) THEN
            ALTER TABLE `word_relations` DROP INDEX `idx_word_relations_word_id`;
        END IF;
    END IF;

    -- translations (ensure idx_translations_word_lang(word_id, lang_code) exists, then drop word_id-only duplicates)
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translations_word_lang'
    ) THEN
        ALTER TABLE `translations` ADD INDEX `idx_translations_word_lang` (`word_id`, `lang_code`);
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translations_word_lang'
    ) THEN
        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translation_word_id'
        ) THEN
            ALTER TABLE `translations` DROP INDEX `idx_translation_word_id`;
        END IF;

        IF EXISTS (
            SELECT 1 FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'translations' AND INDEX_NAME = 'idx_translations_word_id'
        ) THEN
            ALTER TABLE `translations` DROP INDEX `idx_translations_word_id`;
        END IF;
    END IF;

    -- ------------------------------------------------------------------------
    -- PART B: Add 18 missing P0 & P1 indexes
    -- ------------------------------------------------------------------------

    -- P0-1: quiz_questions lookup by topic_item_id + outcome + quiz_id
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quiz_questions' AND INDEX_NAME = 'idx_quiz_questions_topic_item'
    ) THEN
        ALTER TABLE `quiz_questions` ADD INDEX `idx_quiz_questions_topic_item` (`topic_item_id`, `outcome`, `quiz_id`);
    END IF;

    -- P0-2: fsrs_records breakdown by user_id, state, stability
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fsrs_records' AND INDEX_NAME = 'idx_fsrs_user_state_stability'
    ) THEN
        ALTER TABLE `fsrs_records` ADD INDEX `idx_fsrs_user_state_stability` (`user_id`, `state`, `stability`);
    END IF;

    -- P0-3: fsrs_records daily new card count by user_id, created_at
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'fsrs_records' AND INDEX_NAME = 'idx_fsrs_user_created'
    ) THEN
        ALTER TABLE `fsrs_records` ADD INDEX `idx_fsrs_user_created` (`user_id`, `created_at`);
    END IF;

    -- P0-4: study_daily_cards lookup by (user_id, study_date) without collection_id prefix trap
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'study_daily_cards' AND INDEX_NAME = 'idx_sdc_user_date'
    ) THEN
        ALTER TABLE `study_daily_cards` ADD INDEX `idx_sdc_user_date` (`user_id`, `study_date`, `collection_id`);
    END IF;

    -- P0-5: user_words ordered list (avoid filesort on findMyWords / findRecentMyWordsForUser)
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_words' AND INDEX_NAME = 'idx_user_words_user_created'
    ) THEN
        ALTER TABLE `user_words` ADD INDEX `idx_user_words_user_created` (`user_id`, `created_at`, `id`);
    END IF;

    -- P0-6: learning_events user + event_type + created_at (avoid filesort)
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'learning_events' AND INDEX_NAME = 'idx_learning_events_user_type_created'
    ) THEN
        ALTER TABLE `learning_events` ADD INDEX `idx_learning_events_user_type_created` (`user_id`, `event_type`, `created_at`);
    END IF;

    -- P0-7: topics tree listing by (collection_id, parent_id, hidden_at)
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'topics' AND INDEX_NAME = 'idx_topics_coll_parent_hidden'
    ) THEN
        ALTER TABLE `topics` ADD INDEX `idx_topics_coll_parent_hidden` (`collection_id`, `parent_id`, `hidden_at`);
    END IF;

    -- P1-8: quizzes by topic_id
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_topic'
    ) THEN
        ALTER TABLE `quizzes` ADD INDEX `idx_quizzes_topic` (`topic_id`);
    END IF;

    -- P1-9: quizzes completed range per user
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_user_status_completed'
    ) THEN
        ALTER TABLE `quizzes` ADD INDEX `idx_quizzes_user_status_completed` (`user_id`, `status`, `completed_at`);
    END IF;

    -- P1-10: quizzes admin session count by created_at
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'quizzes' AND INDEX_NAME = 'idx_quizzes_created'
    ) THEN
        ALTER TABLE `quizzes` ADD INDEX `idx_quizzes_created` (`created_at`);
    END IF;

    -- P1-11: scan_requests watchdog & detection backfill
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'scan_requests' AND INDEX_NAME = 'idx_scan_requests_status_created'
    ) THEN
        ALTER TABLE `scan_requests` ADD INDEX `idx_scan_requests_status_created` (`status`, `created_at`, `id`);
    END IF;

    -- P1-12: user_notifications admin read count by notification_id
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_notifications' AND INDEX_NAME = 'idx_un_notif_read'
    ) THEN
        ALTER TABLE `user_notifications` ADD INDEX `idx_un_notif_read` (`notification_id`, `is_read`);
    END IF;

    -- P1-13: notifications cleanup scheduler by (type, created_at)
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'notifications' AND INDEX_NAME = 'idx_notifications_type_created'
    ) THEN
        ALTER TABLE `notifications` ADD INDEX `idx_notifications_type_created` (`type`, `created_at`);
    END IF;

    -- P1-14: collections filter by type
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'collections' AND INDEX_NAME = 'idx_collections_type'
    ) THEN
        ALTER TABLE `collections` ADD INDEX `idx_collections_type` (`type`);
    END IF;

    -- P1-15: user_pronunciation_attempts pass count for badges
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_pronunciation_attempts' AND INDEX_NAME = 'idx_upa_user_score'
    ) THEN
        ALTER TABLE `user_pronunciation_attempts` ADD INDEX `idx_upa_user_score` (`user_id`, `accuracy_score`);
    END IF;

    -- P1-16: user_badges unseen badge count & markSeen
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_badges' AND INDEX_NAME = 'idx_user_badges_user_seen'
    ) THEN
        ALTER TABLE `user_badges` ADD INDEX `idx_user_badges_user_seen` (`user_id`, `seen_at`);
    END IF;

    -- P1-17: coin_transactions admin stats range scan
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND INDEX_NAME = 'idx_coin_transactions_created'
    ) THEN
        ALTER TABLE `coin_transactions` ADD INDEX `idx_coin_transactions_created` (`created_at`);
    END IF;

    -- P1-18: streak_freeze_days admin freeze analytics range scan
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'streak_freeze_days' AND INDEX_NAME = 'idx_streak_freeze_date'
    ) THEN
        ALTER TABLE `streak_freeze_days` ADD INDEX `idx_streak_freeze_date` (`frozen_date`);
    END IF;
END//
DELIMITER ;

CALL `db_indexes_v1_apply`();
DROP PROCEDURE IF EXISTS `db_indexes_v1_apply`;

