-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION SCRIPT: NOTIFICATIONS — v4
-- ============================================================================
-- Mục đích: thông báo lên cấp và quét ảnh hoàn tất có loại riêng (LEVEL_UP, SCAN_RESULT) thay vì SYSTEM.
-- SYSTEM chỉ còn là tin admin gửi, nên Admin › Thông báo không còn mỗi lượt lên cấp/quét ảnh của từng người học.
--
-- Ghi chú:
--   - Chạy NGAY TRƯỚC khi khởi động backend có NotificationType.LEVEL_UP/SCAN_RESULT: backend cũ không đọc được
--     hai giá trị mới (hộp thư của người có các dòng này sẽ lỗi).
--   - Idempotent. CHECK mức bảng (DB dựng bằng migration, tên CONSTRAINT_1 hoặc notifications_chk_N) được thay
--     cùng tên. CHECK mức cột (DB do Hibernate dựng, MariaDB đặt tên theo cột `type`) không DROP CONSTRAINT được,
--     nên định nghĩa lại cột để bỏ nó rồi thêm CHECK mức bảng.
--   - Rollback: UPDATE notifications SET type = 'SYSTEM' WHERE type IN ('LEVEL_UP', 'SCAN_RESULT'); rồi đặt lại
--     CHECK về ('SRS_REMINDER', 'SYSTEM', 'STREAK_WARNING') như v2.
-- ============================================================================

SET @chk = (
    SELECT c.CONSTRAINT_NAME FROM information_schema.CHECK_CONSTRAINTS c
    JOIN information_schema.TABLE_CONSTRAINTS t
        ON t.CONSTRAINT_SCHEMA = c.CONSTRAINT_SCHEMA AND t.CONSTRAINT_NAME = c.CONSTRAINT_NAME
    WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME = 'notifications' AND t.CONSTRAINT_TYPE = 'CHECK'
        AND c.CHECK_CLAUSE LIKE '%STREAK_WARNING%' AND c.CHECK_CLAUSE NOT LIKE '%LEVEL_UP%'
    LIMIT 1
);
SET @name = IF(@chk = 'type', 'chk_notifications_type', @chk);
SET @sql = CASE
    WHEN @chk IS NULL THEN 'SELECT 1'
    WHEN @chk = 'type' THEN 'ALTER TABLE `notifications` MODIFY `type` VARCHAR(30) NOT NULL'
    ELSE CONCAT('ALTER TABLE `notifications` DROP CONSTRAINT `', @chk, '`')
END;
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @sql = IF(@chk IS NULL, 'SELECT 1', CONCAT('ALTER TABLE `notifications` ADD CONSTRAINT `', @name, '` CHECK ',
    '(`type` IN (''SRS_REMINDER'', ''SYSTEM'', ''STREAK_WARNING'', ''LEVEL_UP'', ''SCAN_RESULT''))'));
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Keys written by LevelUpService ("LEVEL_UP:{user}:{level}") and ScanNotificationService ("SCAN_RESULT:{request}").
UPDATE `notifications` SET `type` = 'LEVEL_UP' WHERE `type` = 'SYSTEM' AND `dedupe_key` LIKE 'LEVEL\_UP:%';
UPDATE `notifications` SET `type` = 'SCAN_RESULT' WHERE `type` = 'SYSTEM' AND `dedupe_key` LIKE 'SCAN\_RESULT:%';
