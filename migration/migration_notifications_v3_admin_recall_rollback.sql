-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION ROLLBACK: NOTIFICATIONS — v3
-- ============================================================================
-- Mục đích: Rollback các thay đổi của migration_notifications_v3_admin_recall.sql
-- ============================================================================

DROP PROCEDURE IF EXISTS `notif_v3_rollback_ddl`;
DELIMITER //
CREATE PROCEDURE `notif_v3_rollback_ddl`(IN `present` BOOLEAN, IN `ddl` VARCHAR(2000))
BEGIN
    IF `present` THEN
        SET @notif_v3_rollback = `ddl`;
        PREPARE stmt FROM @notif_v3_rollback;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END //
DELIMITER ;

-- Drop index
CALL notif_v3_rollback_ddl(EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND INDEX_NAME = 'idx_notifications_revoked_at'),
    'ALTER TABLE `notifications` DROP INDEX `idx_notifications_revoked_at`');

-- Drop columns
CALL notif_v3_rollback_ddl(EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'recall_reason'),
    'ALTER TABLE `notifications` DROP COLUMN `recall_reason`');

CALL notif_v3_rollback_ddl(EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'revoked_by'),
    'ALTER TABLE `notifications` DROP COLUMN `revoked_by`');

CALL notif_v3_rollback_ddl(EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'revoked_at'),
    'ALTER TABLE `notifications` DROP COLUMN `revoked_at`');

CALL notif_v3_rollback_ddl(EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'recipient_count'),
    'ALTER TABLE `notifications` DROP COLUMN `recipient_count`');

DROP PROCEDURE `notif_v3_rollback_ddl`;
