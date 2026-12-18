-- Run before starting the new backend on MySQL with ddl-auto=validate.
-- DataInitializer upgrades DEFAULT_ENGLISH rows on startup, retaining existing card IDs.
SET @extend_pos_role = (
    SELECT IF(DATA_TYPE = 'enum' AND LOCATE('''PART_OF_SPEECH''', COLUMN_TYPE) = 0,
        CONCAT('ALTER TABLE `template_fields` MODIFY COLUMN `semantic_role` ',
            LEFT(COLUMN_TYPE, CHAR_LENGTH(COLUMN_TYPE) - 1), ',''PART_OF_SPEECH'') NULL'),
        'SELECT 1')
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'template_fields' AND COLUMN_NAME = 'semantic_role'
);
PREPARE pos_role_stmt FROM @extend_pos_role;
EXECUTE pos_role_stmt;
DEALLOCATE PREPARE pos_role_stmt;
