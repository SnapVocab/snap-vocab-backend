-- ============================================================================
-- S-01 (WI-01): grant ROLE_ADMIN to one personal account.
-- ============================================================================
-- Production no longer seeds the shared admin@snapvocab.com account (DataInitializer, dev profile only).
-- Each admin signs up in the app with their own email and password and verifies the email first, so the
-- password never passes through whoever runs this script. Then the server holder runs, for ONE email:
--
--   mysql -h <host> -u <user> -p -e "SET @email = 'name@example.com'; SOURCE ops/admin/grant-admin.sql;" snapvocab
--
-- Only for emails on the approved admin list (DB-01e). Running it against production is an ops action (T3).
-- The role is in the JWT from the next sign-in, so the person signs out and in again.
-- Idempotent: a second run changes nothing. Fails (no row written) when the email has no activated account.
-- Revoke: DELETE FROM user_authorities WHERE authority_name = 'ROLE_ADMIN'
--           AND user_id = (SELECT id FROM users WHERE email = @email);
-- ============================================================================

SET @admin_user_id = (SELECT id FROM users WHERE LOWER(email) = LOWER(@email) AND activated = 1);

SELECT CASE
         WHEN @admin_user_id IS NULL THEN CONCAT('NO CHANGE: no activated account for ', COALESCE(@email, '(SET @email first)'))
         WHEN EXISTS (SELECT 1 FROM user_authorities WHERE user_id = @admin_user_id AND authority_name = 'ROLE_ADMIN')
           THEN CONCAT('NO CHANGE: user ', @admin_user_id, ' already has ROLE_ADMIN')
         ELSE CONCAT('Granting ROLE_ADMIN to user ', @admin_user_id)
       END AS result;

INSERT INTO user_authorities (user_id, authority_name)
SELECT @admin_user_id, 'ROLE_ADMIN' FROM DUAL
WHERE @admin_user_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM user_authorities
                  WHERE user_id = @admin_user_id AND authority_name = 'ROLE_ADMIN');
