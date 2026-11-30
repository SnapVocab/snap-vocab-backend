-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION: SHOP — bổ sung CHECK và composite FK còn thiếu
-- ============================================================================
-- Vì sao: migration_shop.sql định nghĩa các ràng buộc dưới đây trong CREATE TABLE IF NOT EXISTS. Trên local và
-- production, các bảng Shop đã được Hibernate (ddl-auto: update) tạo trước, nên cả câu CREATE bị bỏ qua (chỉ có
-- "Note 1050 Table already exists") và không ràng buộc nào được tạo. Đã đối chiếu: MySQL local 27/11/2026 và DDL
-- backup prod MariaDB 09/11/2026 đều thiếu. Thực nghiệm tái hiện: learning/db-lab/EVIDENCE.md (E1).
--
-- Làm gì: thêm 5 CHECK + 1 composite FK, đúng tên và định nghĩa của migration_shop.sql (chỉ đổi NOT purchasable
-- thành purchasable = 0 cho cột BIT(1)). Không sửa, không xóa hàng nào.
--
-- An toàn dữ liệu:
--   - BƯỚC 0 đếm hàng vi phạm. Có vi phạm ⇒ script dừng ở BƯỚC 1, trước mọi ALTER. Xử lý dữ liệu đó trước.
--   - FOREIGN_KEY_CHECKS = 1: khóa ngoại thêm vào phải kiểm dữ liệu sẵn có (migration_shop.sql đặt 0).
--   - Mỗi ALTER là nguyên tử: nếu thất bại, bảng giữ nguyên.
--   - Idempotent: ràng buộc đã có (theo tên) thì bỏ qua; chạy lại an toàn.
--
-- Ảnh hưởng ứng dụng: không đường ghi nào bị chặn (đã kiểm 27/11): WalletService chỉ được gọi với số tiền khác 0
-- và chặn số dư âm; giá Admin ≥ PRICE_MIN = 1 và bắt buộc khi purchasable; quantity chỉ giảm khi còn; item_type luôn
-- chép từ shop_items.type, và type chỉ sửa được khi item còn DRAFT (chưa ai sở hữu).
--
-- Chạy: mysql/mariadb client mặc định (dừng ở lỗi đầu tiên). Bảng nhỏ; ALTER ADD FOREIGN KEY/CHECK có thể dựng lại
-- bảng (ALGORITHM=COPY) và chặn ghi vào bảng đó trong lúc chạy ⇒ chạy ngoài giờ cao điểm, sau khi sao lưu.
-- Hoàn tác: migration_shop_constraints_v2_rollback.sql (chỉ gỡ ràng buộc).
-- ============================================================================

SET FOREIGN_KEY_CHECKS = 1;

-- ----------------------------------------------------------------------------
-- BƯỚC 0: Dữ liệu vi phạm (mọi dòng phải bằng 0)
-- ----------------------------------------------------------------------------
SELECT 'coin_transactions.amount = 0' AS kiem_tra, COUNT(*) AS vi_pham FROM `coin_transactions` WHERE `amount` = 0
UNION ALL SELECT 'coin_transactions.balance_after < 0', COUNT(*) FROM `coin_transactions` WHERE `balance_after` < 0
UNION ALL SELECT 'shop_items.price <= 0', COUNT(*) FROM `shop_items` WHERE `price` <= 0
UNION ALL SELECT 'shop_items purchasable nhưng price NULL', COUNT(*) FROM `shop_items` WHERE `purchasable` <> 0 AND `price` IS NULL
UNION ALL SELECT 'user_items.quantity < 0', COUNT(*) FROM `user_items` WHERE `quantity` < 0
UNION ALL SELECT 'user_items.item_type <> shop_items.type', COUNT(*)
          FROM `user_items` ui LEFT JOIN `shop_items` si ON si.`id` = ui.`shop_item_id` AND si.`type` = ui.`item_type`
          WHERE si.`id` IS NULL;

-- Composite FK cần hai cột cùng charset/collation (prod 09/11: cả hai utf8mb4_unicode_ci). Khác nhau ⇒ ALTER ở
-- BƯỚC 4 thất bại (bảng giữ nguyên) — khi đó dừng và xử lý collation trước, không bỏ qua FK.
SELECT TABLE_NAME, COLUMN_NAME, CHARACTER_SET_NAME, COLLATION_NAME FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND ((TABLE_NAME = 'shop_items' AND COLUMN_NAME = 'type')
   OR (TABLE_NAME = 'user_items' AND COLUMN_NAME = 'item_type'));

-- ----------------------------------------------------------------------------
-- BƯỚC 1: Dừng nếu có vi phạm. Câu "lệnh" dưới là cố ý không hợp lệ để client báo lỗi kèm thông điệp và dừng.
-- ----------------------------------------------------------------------------
SET @violations = (SELECT COUNT(*) FROM `coin_transactions` WHERE `amount` = 0 OR `balance_after` < 0)
                + (SELECT COUNT(*) FROM `shop_items` WHERE `price` <= 0 OR (`purchasable` <> 0 AND `price` IS NULL))
                + (SELECT COUNT(*) FROM `user_items` WHERE `quantity` < 0)
                + (SELECT COUNT(*) FROM `user_items` ui LEFT JOIN `shop_items` si
                     ON si.`id` = ui.`shop_item_id` AND si.`type` = ui.`item_type` WHERE si.`id` IS NULL);
SET @guard = IF(@violations = 0, 'SELECT ''Khong co du lieu vi pham'' AS ket_qua',
                'DUNG_MIGRATION_CO_DU_LIEU_VI_PHAM_XEM_BUOC_0');
PREPARE stmt_guard FROM @guard;
EXECUTE stmt_guard;
DEALLOCATE PREPARE stmt_guard;

-- ----------------------------------------------------------------------------
-- BƯỚC 2: CHECK trên coin_transactions
-- ----------------------------------------------------------------------------
SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND CONSTRAINT_NAME = 'chk_coin_transactions_amount'),
    'SELECT 1',
    'ALTER TABLE `coin_transactions` ADD CONSTRAINT `chk_coin_transactions_amount` CHECK (`amount` <> 0)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'coin_transactions' AND CONSTRAINT_NAME = 'chk_coin_transactions_balance_after'),
    'SELECT 1',
    'ALTER TABLE `coin_transactions` ADD CONSTRAINT `chk_coin_transactions_balance_after` CHECK (`balance_after` >= 0)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- BƯỚC 3: CHECK trên shop_items
-- ----------------------------------------------------------------------------
SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shop_items' AND CONSTRAINT_NAME = 'chk_shop_items_price'),
    'SELECT 1',
    'ALTER TABLE `shop_items` ADD CONSTRAINT `chk_shop_items_price` CHECK (`price` IS NULL OR `price` > 0)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- purchasable là BIT(1): so với 0 thay vì NOT purchasable để không phụ thuộc cách engine ép kiểu BIT.
SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'shop_items' AND CONSTRAINT_NAME = 'chk_shop_items_purchasable'),
    'SELECT 1',
    'ALTER TABLE `shop_items` ADD CONSTRAINT `chk_shop_items_purchasable` CHECK (`purchasable` = 0 OR `price` IS NOT NULL)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- BƯỚC 4: user_items — CHECK quantity và composite FK (shop_item_id, item_type) -> shop_items (id, type)
-- uq_shop_items_id_type (id, type) đã có trên local và prod; FK một cột shop_item_id hiện có được giữ nguyên.
-- ----------------------------------------------------------------------------
SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_items' AND CONSTRAINT_NAME = 'chk_user_items_quantity'),
    'SELECT 1',
    'ALTER TABLE `user_items` ADD CONSTRAINT `chk_user_items_quantity` CHECK (`quantity` >= 0)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(EXISTS(SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'user_items' AND CONSTRAINT_NAME = 'fk_user_items_shop_item_type'),
    'SELECT 1',
    'ALTER TABLE `user_items` ADD CONSTRAINT `fk_user_items_shop_item_type` FOREIGN KEY (`shop_item_id`, `item_type`) REFERENCES `shop_items` (`id`, `type`)'));
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- BƯỚC 5: Xác minh — phải liệt kê đủ 6 ràng buộc
-- ----------------------------------------------------------------------------
SELECT TABLE_NAME, CONSTRAINT_NAME, CONSTRAINT_TYPE FROM information_schema.TABLE_CONSTRAINTS
WHERE TABLE_SCHEMA = DATABASE()
  AND CONSTRAINT_NAME IN ('chk_coin_transactions_amount', 'chk_coin_transactions_balance_after', 'chk_shop_items_price',
                          'chk_shop_items_purchasable', 'chk_user_items_quantity', 'fk_user_items_shop_item_type')
ORDER BY TABLE_NAME, CONSTRAINT_NAME;
