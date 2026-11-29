# Quy ước viết và chạy migration

Schema của staging/production chỉ đổi qua các file trong thư mục này (`ddl-auto: validate`). Profile `dev`/`test` được
`StartupSafetyCheck` (SEC-01) giới hạn vào DB trên máy local, nên Hibernate `ddl-auto: update` không thể chạm DB dùng chung.

## Quy tắc

1. **Không dựa vào `CREATE TABLE IF NOT EXISTS` để tạo ràng buộc.** Nếu bảng đã có (Hibernate tạo trước, hoặc
   môi trường khác), cả câu bị bỏ qua — MySQL/MariaDB chỉ để lại `Note 1050 Table … already exists`, không lỗi.
   Đây là lý do các CHECK và composite FK của `migration_shop.sql` không có trên local lẫn prod (xem
   `migration_shop_constraints_v2.sql`). Dùng `CREATE TABLE IF NOT EXISTS` cho bảng mới, rồi thêm từng
   CHECK/FK/UNIQUE bằng `ALTER TABLE … ADD CONSTRAINT` có kiểm tra `information_schema` trước (mẫu trong
   `migration_shop_constraints_v2.sql`).
2. **Đặt tên mọi ràng buộc** (`uq_…`, `fk_…`, `chk_…`, `idx_…`). Tên kiểu `FK5d89p…`/`UK6dot…` là do Hibernate sinh;
   gặp chúng ở staging/prod nghĩa là bảng không được tạo bởi migration.
3. **`SET FOREIGN_KEY_CHECKS = 1` khi thêm FK** để FK kiểm dữ liệu sẵn có. Tắt nó thì FK được thêm mà không kiểm.
4. **Kiểm dữ liệu vi phạm trước khi thêm ràng buộc** và dừng script nếu có (mẫu BƯỚC 0–1 của
   `migration_shop_constraints_v2.sql`). Không sửa dữ liệu ngầm trong cùng file thêm ràng buộc.
5. **Idempotent**: chạy lại không lỗi, không đổi gì thêm.
6. **Có file `_rollback.sql`** cho thay đổi schema, chỉ hoàn tác schema, không xóa dữ liệu nghiệp vụ.
7. **UPDATE có điều kiện phải báo số hàng** (`SELECT ROW_COUNT()`): điều kiện không khớp thì “thành công” với 0 hàng
   (ví dụ `migration_badges_streak_copy_v2.sql` trên DB còn mô tả gốc).
8. **Thứ tự phụ thuộc** ghi ở đầu file (“chạy SAU …”), như `migration_badges_streak_copy_v2.sql`.

## Chạy

1. Sao lưu (`config/db-backups/`, đặt tên `<môi trường>-<bảng>-before-<việc>-<ngày>.sql`).
2. Chạy trên bản sao của môi trường đích trước (staging hoặc DB dựng từ dump), đọc hết output.
3. Chạy bằng client mặc định (dừng ở lỗi đầu tiên; không dùng `--force`).
4. Xác minh sau khi chạy: `SHOW CREATE TABLE`, `SHOW WARNINGS`, bảng xác minh ở cuối script.
