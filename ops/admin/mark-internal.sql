-- ============================================================================
-- PD-ANL-02: mark ONE team/QA account as internal, so Dashboard and Phân tích stop counting it.
-- ============================================================================
-- Run after migration/migration_users_is_internal_v1.sql, once per email on the confirmed internal list:
--
--   mysql -h <host> -u <user> -p -e "SET @email = 'name@example.com'; SOURCE ops/admin/mark-internal.sql;" snapvocab
--
-- Statistics only: the account keeps its role, sign-in and data. The stats read the flag on every call, so the
-- account drops out of every period, past ones included, at once. Running it against production is an ops action.
-- Idempotent. Fails (no row written) when the email has no account.
-- Undo: UPDATE users SET is_internal = FALSE WHERE LOWER(email) = LOWER(@email);
-- ============================================================================

-- Compared as bytes: @email has the session's collation, which need not match the column's (error 1267 on MySQL 9).
SET @internal_user_id = (SELECT id FROM users WHERE CAST(LOWER(email) AS BINARY) = CAST(LOWER(@email) AS BINARY));

SELECT CASE
         WHEN @internal_user_id IS NULL THEN CONCAT('NO CHANGE: no account for ', COALESCE(@email, '(SET @email first)'))
         WHEN (SELECT is_internal FROM users WHERE id = @internal_user_id) THEN CONCAT('NO CHANGE: user ', @internal_user_id, ' is already internal')
         ELSE CONCAT('Marking user ', @internal_user_id, ' as internal')
       END AS result;

UPDATE users SET is_internal = TRUE WHERE id = @internal_user_id AND is_internal = FALSE;
SELECT ROW_COUNT() AS rows_changed;
