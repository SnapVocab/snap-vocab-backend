-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION: users.is_internal (tài khoản nội bộ)
-- ============================================================================
-- Traceability: PD-ANL-02 (PO 2026-11-29): cờ phân loại dữ liệu thống kê, độc lập với quyền truy cập.
--   Dashboard và Phân tích (module adminstats) loại tài khoản có is_internal = TRUE khỏi mọi tử số, mẫu số,
--   kỳ hiện tại, kỳ so sánh và dữ liệu lịch sử (AdminStatsRepository.LEARNER). Không đổi JWT, quyền hay audit.
--
-- Thứ tự phát hành: chạy script này TRƯỚC khi deploy backend có cột `users.is_internal` (ddl-auto: validate).
-- Sau đó đánh dấu tài khoản team/QA bằng ops/admin/mark-internal.sql theo danh sách đã xác nhận.
-- Idempotent: chạy lại không lỗi, không đổi gì thêm. Rollback: migration_users_is_internal_v1_rollback.sql.
-- ============================================================================

SET @sql = (
    SELECT IF(COUNT(*) = 0,
              'ALTER TABLE `users` ADD COLUMN `is_internal` BOOLEAN NOT NULL DEFAULT FALSE',
              'SELECT ''is_internal already exists'' AS note')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'is_internal'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Xác minh: một dòng, NOT NULL, mặc định 0; mọi tài khoản hiện có là 0 cho tới khi chạy mark-internal.sql.
SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'is_internal';
SELECT COUNT(*) AS users, CAST(SUM(is_internal) AS SIGNED) AS internal FROM users;
