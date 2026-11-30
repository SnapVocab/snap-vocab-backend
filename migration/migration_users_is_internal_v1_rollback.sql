-- Hoàn tác migration_users_is_internal_v1.sql. Chỉ chạy SAU khi đã quay backend về bản không có cột này
-- (ddl-auto: validate sẽ dừng backend mới nếu thiếu cột). Mất danh sách tài khoản nội bộ đã đánh dấu.
SET @sql = (
    SELECT IF(COUNT(*) > 0, 'ALTER TABLE `users` DROP COLUMN `is_internal`', 'SELECT ''is_internal not present'' AS note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'is_internal'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
