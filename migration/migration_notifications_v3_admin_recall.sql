-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION SCRIPT: NOTIFICATIONS — v3 (ADMIN RECALL & STATS)
-- ============================================================================
-- Traceability:
--   SnapAdmin Notification Subsystem: docs/decisions/admin_notification.md
--
-- Mục đích:
--   1. Thêm các cột phục vụ quản lý, truy vết và thu hồi thông báo trên bảng `notifications`:
--      - `recipient_count`: Số lượng người học được phân phối tại thời điểm phát hành.
--      - `revoked_at`: Thời điểm quản trị viên thu hồi thông báo (NULL nếu đang hoạt động).
--      - `revoked_by`: Email / tài khoản của admin thực hiện thu hồi.
--      - `recall_reason`: Lý do thu hồi (bắt buộc khi thu hồi).
--   2. Index `idx_notifications_revoked_at` để lọc nhanh trạng thái Đang hoạt động / Đã thu hồi.
--   3. Cập nhật CHECK constraint `chk_aal_action` trên bảng `admin_audit_logs` để hỗ trợ
--      hành động kiểm toán mới: `SYSTEM_NOTIFICATION_REVOKED`.
--   4. Backfill số lượng `recipient_count` cho các thông báo lịch sử hiện có.
--
-- Ghi chú:
--   - Hoàn toàn tương thích ngược (Backward Compatible): các cột mới đều có giá trị DEFAULT hoặc NULL.
--   - Script idempotent: kiểm tra sự tồn tại trong `information_schema` trước khi thêm.
--   - Chạy được trên cả MariaDB (dev/prod) và MySQL 8/9 (local/test).
-- ============================================================================

DROP PROCEDURE IF EXISTS `notif_v3_ddl`;
DELIMITER //
CREATE PROCEDURE `notif_v3_ddl`(IN `missing` BOOLEAN, IN `ddl` VARCHAR(2000))
BEGIN
    IF `missing` THEN
        SET @notif_v3_ddl = `ddl`;
        PREPARE stmt FROM @notif_v3_ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END //
DELIMITER ;

-- BƯỚC 1: Thêm recipient_count vào notifications
CALL notif_v3_ddl(NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'recipient_count'),
    'ALTER TABLE `notifications` ADD COLUMN `recipient_count` INT NOT NULL DEFAULT 0 AFTER `dedupe_key`');

-- BƯỚC 2: Thêm revoked_at vào notifications
CALL notif_v3_ddl(NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'revoked_at'),
    'ALTER TABLE `notifications` ADD COLUMN `revoked_at` DATETIME(6) NULL AFTER `recipient_count`');

-- BƯỚC 3: Thêm revoked_by vào notifications
CALL notif_v3_ddl(NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'revoked_by'),
    'ALTER TABLE `notifications` ADD COLUMN `revoked_by` VARCHAR(255) NULL AFTER `revoked_at`');

-- BƯỚC 4: Thêm recall_reason vào notifications
CALL notif_v3_ddl(NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND COLUMN_NAME = 'recall_reason'),
    'ALTER TABLE `notifications` ADD COLUMN `recall_reason` VARCHAR(500) NULL AFTER `revoked_by`');

-- BƯỚC 5: Thêm index cho revoked_at
CALL notif_v3_ddl(NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
        AND TABLE_NAME = 'notifications' AND INDEX_NAME = 'idx_notifications_revoked_at'),
    'ALTER TABLE `notifications` ADD INDEX `idx_notifications_revoked_at` (`revoked_at`)');

-- BƯỚC 6: Backfill recipient_count cho các thông báo cũ
UPDATE `notifications` n
SET `recipient_count` = (
    SELECT COUNT(*) FROM `user_notifications` un WHERE un.notification_id = n.id
)
WHERE n.recipient_count = 0;

-- BƯỚC 7: Cập nhật CHECK constraint chk_aal_action trên admin_audit_logs nếu bảng đã tồn tại
SET @has_aal = (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'admin_audit_logs');
SET @has_chk = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'admin_audit_logs' AND CONSTRAINT_NAME = 'chk_aal_action');

SET @drop_sql = IF(@has_aal > 0 AND @has_chk > 0, 'ALTER TABLE `admin_audit_logs` DROP CONSTRAINT `chk_aal_action`', 'SELECT 1');
PREPARE stmt FROM @drop_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @add_sql = IF(@has_aal > 0, 
    'ALTER TABLE `admin_audit_logs` ADD CONSTRAINT `chk_aal_action` CHECK (`action` IN (''SHOP_ITEM_CREATED'', ''SHOP_ITEM_UPDATED'', ''SHOP_ITEM_PUBLISHED'', ''SHOP_ITEM_ARCHIVED'', ''SHOP_ITEM_DELETED'', ''MISSION_TEMPLATE_CREATED'', ''MISSION_TEMPLATE_UPDATED'', ''MISSION_TEMPLATE_ENABLED'', ''MISSION_TEMPLATE_DISABLED'', ''BADGE_UPDATED'', ''BADGE_ENABLED'', ''BADGE_DISABLED'', ''COLLECTION_CREATED'', ''COLLECTION_UPDATED'', ''COLLECTION_DELETED'', ''TOPIC_CREATED'', ''TOPIC_UPDATED'', ''TOPIC_DELETED'', ''TOPIC_HIDDEN'', ''TOPIC_RESTORED'', ''TOPIC_ITEM_ADDED'', ''TOPIC_ITEM_UPDATED'', ''TOPIC_ITEM_DELETED'', ''TOPIC_TEMPLATE_CHANGED'', ''TOPIC_SCHEMA_CHANGED'', ''CARD_TEMPLATE_UPDATED'', ''CARD_TEMPLATE_DEFAULT_CHANGED'', ''SYSTEM_NOTIFICATION_SENT'', ''WORD_CREATED'', ''WORD_UPDATED'', ''WORD_DELETED'', ''WORD_RESTORED'', ''SCAN_LABEL_MAPPED'', ''LEARNER_BANNED'', ''LEARNER_UNBANNED'', ''LEARNER_PASSWORD_RESET_SENT'', ''SYSTEM_NOTIFICATION_REVOKED''))',
    'SELECT 1'
);
PREPARE stmt FROM @add_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

DROP PROCEDURE `notif_v3_ddl`;
