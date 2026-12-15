-- Apply before deploying POST /api/admin/words. Imported rows keep NULL in admin_created.
DROP PROCEDURE IF EXISTS admin_dictionary_create_v1;
DELIMITER //
CREATE PROCEDURE admin_dictionary_create_v1()
BEGIN
    DECLARE done BOOLEAN DEFAULT FALSE;
    DECLARE check_name VARCHAR(128);
    DECLARE old_clause LONGTEXT;
    DECLARE action_checks CURSOR FOR
        SELECT tc.CONSTRAINT_NAME, cc.CHECK_CLAUSE
        FROM information_schema.TABLE_CONSTRAINTS tc
        JOIN information_schema.CHECK_CONSTRAINTS cc
          ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
        WHERE tc.TABLE_SCHEMA = DATABASE() AND tc.TABLE_NAME = 'admin_audit_logs'
          AND tc.CONSTRAINT_TYPE = 'CHECK' AND cc.CHECK_CLAUSE LIKE '%WORD_UPDATED%'
          AND cc.CHECK_CLAUSE NOT LIKE '%WORD_CREATED%';
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;

    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'words' AND COLUMN_NAME = 'admin_created') THEN
        ALTER TABLE words ADD COLUMN admin_created BOOLEAN NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'words' AND INDEX_NAME = 'uq_admin_headword') THEN
        ALTER TABLE words ADD UNIQUE INDEX uq_admin_headword (word, lang_code, admin_created);
    END IF;

    OPEN action_checks;
    widen_checks: LOOP
        FETCH action_checks INTO check_name, old_clause;
        IF done THEN LEAVE widen_checks; END IF;
        -- MySQL escapes quotes around enum values in CHECK_CLAUSE. MariaDB returns plain quotes.
        SET old_clause = REPLACE(old_clause, CONCAT(CHAR(92), CHAR(39)), CHAR(39));
        SET @ddl = CONCAT('ALTER TABLE admin_audit_logs DROP CONSTRAINT `', check_name,
            '`, ADD CONSTRAINT `', check_name, '` CHECK ((', old_clause, ') OR action = ''WORD_CREATED'')');
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END LOOP;
    CLOSE action_checks;
END //
DELIMITER ;
CALL admin_dictionary_create_v1();
DROP PROCEDURE admin_dictionary_create_v1;
