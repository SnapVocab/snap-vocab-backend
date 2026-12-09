-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION SCRIPT: PRONUNCIATION LEARNING — v1
-- ============================================================================
-- Creates 5 pronunciation tables + widens CHECK/ENUM values for Missions,
-- Badges, Learning Events, and Experience Logs so pronunciation practice
-- integrates seamlessly into XP, Streaks, Daily Missions, and Badges.
-- Safe & idempotent on MariaDB / MySQL 8 with ddl-auto: validate.
-- ============================================================================

CREATE TABLE IF NOT EXISTS `pronunciation_units` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `code` VARCHAR(64) NOT NULL,
    `title` VARCHAR(120) NOT NULL,
    `description` VARCHAR(500) NOT NULL,
    `sort_order` INT NOT NULL,
    `created_at` DATETIME(6) NOT NULL,
    `updated_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_pronunciation_units_code` (`code`),
    KEY `idx_pron_units_sort` (`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `pronunciation_lessons` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `unit_id` BIGINT NOT NULL,
    `code` VARCHAR(64) NOT NULL,
    `title` VARCHAR(150) NOT NULL,
    `target_phonemes_json` TEXT NOT NULL,
    `tip_vi` TEXT NOT NULL,
    `sort_order` INT NOT NULL,
    `created_at` DATETIME(6) NOT NULL,
    `updated_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_pronunciation_lessons_code` (`code`),
    KEY `idx_pron_lessons_unit_sort` (`unit_id`, `sort_order`),
    CONSTRAINT `fk_pron_lessons_unit` FOREIGN KEY (`unit_id`) REFERENCES `pronunciation_units` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `pronunciation_lesson_items` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `lesson_id` BIGINT NOT NULL,
    `text` VARCHAR(255) NOT NULL,
    `ipa` VARCHAR(255) NOT NULL,
    `meaning_vi` VARCHAR(255) NOT NULL,
    `item_type` VARCHAR(20) NOT NULL,
    `word_id` BIGINT NULL,
    `sort_order` INT NOT NULL,
    `created_at` DATETIME(6) NOT NULL,
    `updated_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_pron_items_lesson_sort` (`lesson_id`, `sort_order`),
    KEY `idx_pron_items_word` (`word_id`),
    CONSTRAINT `fk_pron_items_lesson` FOREIGN KEY (`lesson_id`) REFERENCES `pronunciation_lessons` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `user_pronunciation_attempts` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `word_id` BIGINT NULL,
    `lesson_item_id` BIGINT NULL,
    `reference_text` VARCHAR(255) NOT NULL,
    `accuracy_score` DOUBLE NOT NULL DEFAULT 0,
    `fluency_score` DOUBLE NOT NULL DEFAULT 0,
    `completeness_score` DOUBLE NOT NULL DEFAULT 0,
    `pron_score` DOUBLE NOT NULL DEFAULT 0,
    `error_type` VARCHAR(40) NOT NULL DEFAULT 'None',
    `phonemes_json` LONGTEXT NULL,
    `xp_awarded` INT NOT NULL DEFAULT 0,
    `created_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_upa_user_created` (`user_id`, `created_at`),
    KEY `idx_upa_user_item` (`user_id`, `lesson_item_id`),
    KEY `idx_upa_user_word` (`user_id`, `word_id`),
    CONSTRAINT `fk_upa_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS `user_phoneme_stats` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `user_id` BIGINT NOT NULL,
    `phoneme` VARCHAR(32) NOT NULL,
    `avg_score` DOUBLE NOT NULL DEFAULT 0,
    `attempts_count` INT NOT NULL DEFAULT 0,
    `last_practiced_at` DATETIME(6) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uq_user_phoneme_stats` (`user_id`, `phoneme`),
    KEY `idx_ups_user_avg` (`user_id`, `avg_score`),
    CONSTRAINT `fk_ups_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Widen existing CHECK and ENUM constraints idempotently
DROP PROCEDURE IF EXISTS `pron_v1_widen`;

DELIMITER //
CREATE PROCEDURE `pron_v1_widen`()
BEGIN
    DECLARE chk_name VARCHAR(128);
    DECLARE col_type TEXT;

    -- 1. badges.metric CHECK
    SELECT cc.CONSTRAINT_NAME INTO chk_name
      FROM information_schema.CHECK_CONSTRAINTS cc
     WHERE cc.CONSTRAINT_SCHEMA = DATABASE() AND cc.TABLE_NAME = 'badges'
       AND cc.CHECK_CLAUSE LIKE '%metric%' AND cc.CHECK_CLAUSE NOT LIKE '%PRONUNCIATION_PRACTICED%'
     LIMIT 1;
    IF chk_name IS NOT NULL THEN
        SET @ddl = CONCAT('ALTER TABLE `badges` DROP CONSTRAINT `', chk_name, '`');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'badges' AND CHECK_CLAUSE LIKE '%PRONUNCIATION_PRACTICED%') THEN
        ALTER TABLE `badges` ADD CONSTRAINT `chk_badges_metric_values`
            CHECK (`metric` IN ('LONGEST_STREAK_DAYS', 'QUIZ_COMPLETED', 'PERFECT_QUIZ', 'DISTINCT_WORDS_ADDED', 'PRONUNCIATION_PRACTICED'));
    END IF;

    -- 2. mission_templates.category CHECK
    SET chk_name = NULL;
    SELECT cc.CONSTRAINT_NAME INTO chk_name
      FROM information_schema.CHECK_CONSTRAINTS cc
     WHERE cc.CONSTRAINT_SCHEMA = DATABASE() AND cc.TABLE_NAME = 'mission_templates'
       AND cc.CHECK_CLAUSE LIKE '%category%' AND cc.CHECK_CLAUSE NOT LIKE '%PRONUNCIATION%'
     LIMIT 1;
    IF chk_name IS NOT NULL THEN
        SET @ddl = CONCAT('ALTER TABLE `mission_templates` DROP CONSTRAINT `', chk_name, '`');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'mission_templates' AND CHECK_CLAUSE LIKE '%category%' AND CHECK_CLAUSE LIKE '%PRONUNCIATION%') THEN
        ALTER TABLE `mission_templates` ADD CONSTRAINT `chk_mission_templates_category_values`
            CHECK (`category` IN ('SCAN', 'VOCABULARY', 'FLASHCARD', 'SRS', 'QUIZ', 'PRONUNCIATION', 'RETENTION', 'SHOP'));
    END IF;

    -- 3. mission_templates.trigger_event CHECK
    SET chk_name = NULL;
    SELECT cc.CONSTRAINT_NAME INTO chk_name
      FROM information_schema.CHECK_CONSTRAINTS cc
     WHERE cc.CONSTRAINT_SCHEMA = DATABASE() AND cc.TABLE_NAME = 'mission_templates'
       AND cc.CHECK_CLAUSE LIKE '%trigger_event%' AND cc.CHECK_CLAUSE LIKE '%QUIZ_COMPLETED%'
       AND cc.CHECK_CLAUSE NOT LIKE '%min_quiz_accuracy_percent%' AND cc.CHECK_CLAUSE NOT LIKE '%PRONUNCIATION_PRACTICED%'
     LIMIT 1;
    IF chk_name IS NOT NULL THEN
        SET @ddl = CONCAT('ALTER TABLE `mission_templates` DROP CONSTRAINT `', chk_name, '`');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'mission_templates' AND CHECK_CLAUSE LIKE '%PRONUNCIATION_PRACTICED%'
            AND CHECK_CLAUSE NOT LIKE '%min_quiz_accuracy_percent%') THEN
        ALTER TABLE `mission_templates` ADD CONSTRAINT `chk_mission_templates_trigger_event_v3`
            CHECK (`trigger_event` IN ('QUIZ_COMPLETED', 'LEARNING_ACTIVITY_RECORDED', 'TOPIC_ITEM_CREATED', 'SHOP_ITEM_PURCHASED', 'BOOSTER_USED', 'SRS_REVIEW_COMPLETED', 'SCAN_WORD_SAVED', 'PRONUNCIATION_PRACTICED'));
    END IF;

    -- 4. mission_templates quiz filters CHECK (allow min_quiz_accuracy_percent on PRONUNCIATION_PRACTICED)
    IF EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'mission_templates' AND CONSTRAINT_NAME = 'chk_mission_templates_quiz_filters'
            AND CHECK_CLAUSE NOT LIKE '%PRONUNCIATION_PRACTICED%') THEN
        ALTER TABLE `mission_templates` DROP CONSTRAINT `chk_mission_templates_quiz_filters`;
        ALTER TABLE `mission_templates` ADD CONSTRAINT `chk_mission_templates_quiz_filters` CHECK (
            (`min_quiz_accuracy_percent` IS NULL OR `min_quiz_accuracy_percent` BETWEEN 1 AND 100)
            AND (`quiz_requested_count` IS NULL OR `quiz_requested_count` IN (5, 10, 20))
            AND (`trigger_event` IN ('QUIZ_COMPLETED', 'PRONUNCIATION_PRACTICED') OR (`min_quiz_accuracy_percent` IS NULL AND `quiz_requested_count` IS NULL))
            AND (`quiz_requested_count` IS NULL OR `trigger_event` = 'QUIZ_COMPLETED'));
    END IF;

    -- 5. user_daily_missions.category CHECK
    SET chk_name = NULL;
    SELECT cc.CONSTRAINT_NAME INTO chk_name
      FROM information_schema.CHECK_CONSTRAINTS cc
     WHERE cc.CONSTRAINT_SCHEMA = DATABASE() AND cc.TABLE_NAME = 'user_daily_missions'
       AND cc.CHECK_CLAUSE LIKE '%category%' AND cc.CHECK_CLAUSE NOT LIKE '%PRONUNCIATION%'
     LIMIT 1;
    IF chk_name IS NOT NULL THEN
        SET @ddl = CONCAT('ALTER TABLE `user_daily_missions` DROP CONSTRAINT `', chk_name, '`');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'user_daily_missions' AND CHECK_CLAUSE LIKE '%category%' AND CHECK_CLAUSE LIKE '%PRONUNCIATION%') THEN
        ALTER TABLE `user_daily_missions` ADD CONSTRAINT `chk_udm_category_values`
            CHECK (`category` IN ('SCAN', 'VOCABULARY', 'FLASHCARD', 'SRS', 'QUIZ', 'PRONUNCIATION', 'RETENTION', 'SHOP'));
    END IF;

    -- 6. user_daily_missions.trigger_event CHECK
    SET chk_name = NULL;
    SELECT cc.CONSTRAINT_NAME INTO chk_name
      FROM information_schema.CHECK_CONSTRAINTS cc
     WHERE cc.CONSTRAINT_SCHEMA = DATABASE() AND cc.TABLE_NAME = 'user_daily_missions'
       AND cc.CHECK_CLAUSE LIKE '%trigger_event%' AND cc.CHECK_CLAUSE LIKE '%QUIZ_COMPLETED%'
       AND cc.CHECK_CLAUSE NOT LIKE '%min_quiz_accuracy_percent%' AND cc.CHECK_CLAUSE NOT LIKE '%PRONUNCIATION_PRACTICED%'
     LIMIT 1;
    IF chk_name IS NOT NULL THEN
        SET @ddl = CONCAT('ALTER TABLE `user_daily_missions` DROP CONSTRAINT `', chk_name, '`');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'user_daily_missions' AND CHECK_CLAUSE LIKE '%PRONUNCIATION_PRACTICED%'
            AND CHECK_CLAUSE NOT LIKE '%min_quiz_accuracy_percent%') THEN
        ALTER TABLE `user_daily_missions` ADD CONSTRAINT `chk_udm_trigger_event_v3`
            CHECK (`trigger_event` IN ('QUIZ_COMPLETED', 'LEARNING_ACTIVITY_RECORDED', 'TOPIC_ITEM_CREATED', 'SHOP_ITEM_PURCHASED', 'BOOSTER_USED', 'SRS_REVIEW_COMPLETED', 'SCAN_WORD_SAVED', 'PRONUNCIATION_PRACTICED'));
    END IF;

    -- 7. user_daily_missions quiz filters CHECK
    IF EXISTS (SELECT 1 FROM information_schema.CHECK_CONSTRAINTS WHERE CONSTRAINT_SCHEMA = DATABASE()
            AND TABLE_NAME = 'user_daily_missions' AND CONSTRAINT_NAME = 'chk_user_daily_missions_quiz_filters'
            AND CHECK_CLAUSE NOT LIKE '%PRONUNCIATION_PRACTICED%') THEN
        ALTER TABLE `user_daily_missions` DROP CONSTRAINT `chk_user_daily_missions_quiz_filters`;
        ALTER TABLE `user_daily_missions` ADD CONSTRAINT `chk_user_daily_missions_quiz_filters` CHECK (
            (`min_quiz_accuracy_percent` IS NULL OR `min_quiz_accuracy_percent` BETWEEN 1 AND 100)
            AND (`quiz_requested_count` IS NULL OR `quiz_requested_count` IN (5, 10, 20))
            AND (`trigger_event` IN ('QUIZ_COMPLETED', 'PRONUNCIATION_PRACTICED') OR (`min_quiz_accuracy_percent` IS NULL AND `quiz_requested_count` IS NULL))
            AND (`quiz_requested_count` IS NULL OR `trigger_event` = 'QUIZ_COMPLETED'));
    END IF;

    -- 8. learning_events.event_type ENUM
    SELECT COLUMN_TYPE INTO col_type FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'learning_events' AND COLUMN_NAME = 'event_type';
    IF col_type LIKE 'enum(%' AND col_type NOT LIKE '%''PRONUNCIATION_PRACTICED''%' THEN
        SET @ddl = CONCAT('ALTER TABLE `learning_events` MODIFY `event_type` ',
            LEFT(col_type, CHAR_LENGTH(col_type) - 1), ',''PRONUNCIATION_PRACTICED'') NOT NULL');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;

    -- 9. experience_logs.source_type ENUM
    SELECT COLUMN_TYPE INTO col_type FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'experience_logs' AND COLUMN_NAME = 'source_type';
    IF col_type LIKE 'enum(%' AND col_type NOT LIKE '%''PRONUNCIATION''%' THEN
        SET @ddl = CONCAT('ALTER TABLE `experience_logs` MODIFY `source_type` ',
            LEFT(col_type, CHAR_LENGTH(col_type) - 1), ',''PRONUNCIATION'') NOT NULL');
        PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
    END IF;
END//
DELIMITER ;

CALL `pron_v1_widen`();
DROP PROCEDURE IF EXISTS `pron_v1_widen`;

