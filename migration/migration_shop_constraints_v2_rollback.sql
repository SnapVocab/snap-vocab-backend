-- ============================================================================
-- ROLLBACK: migration_shop_constraints_v2.sql — gỡ 5 CHECK + 1 composite FK. Không đụng tới dữ liệu.
-- Chỉ chạy khi cần hoàn tác (vd ràng buộc chặn một đường ghi chưa lường trước). Idempotent.
-- Index tự tạo cho composite FK (cùng tên fk_user_items_shop_item_type) được để lại: vô hại, và MySQL không cho
-- xóa nó khi còn FK; xóa riêng sau nếu muốn.
-- ============================================================================

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_items' AND CONSTRAINT_NAME = 'fk_user_items_shop_item_type'),
    'ALTER TABLE `user_items` DROP FOREIGN KEY `fk_user_items_shop_item_type`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_items' AND CONSTRAINT_NAME = 'chk_user_items_quantity'),
    'ALTER TABLE `user_items` DROP CONSTRAINT `chk_user_items_quantity`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shop_items' AND CONSTRAINT_NAME = 'chk_shop_items_purchasable'),
    'ALTER TABLE `shop_items` DROP CONSTRAINT `chk_shop_items_purchasable`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shop_items' AND CONSTRAINT_NAME = 'chk_shop_items_price'),
    'ALTER TABLE `shop_items` DROP CONSTRAINT `chk_shop_items_price`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND CONSTRAINT_NAME = 'chk_coin_transactions_balance_after'),
    'ALTER TABLE `coin_transactions` DROP CONSTRAINT `chk_coin_transactions_balance_after`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND CONSTRAINT_NAME = 'chk_coin_transactions_amount'),
    'ALTER TABLE `coin_transactions` DROP CONSTRAINT `chk_coin_transactions_amount`', 'SELECT 1'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
