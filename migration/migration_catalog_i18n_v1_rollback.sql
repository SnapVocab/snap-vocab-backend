-- Rollback of migration_catalog_i18n_v1.sql: drops every English twin column (and the English copy in them).
-- Run with the backend that predates catalog i18n; the new backend expects these columns. MariaDB only.

ALTER TABLE badges DROP COLUMN IF EXISTS name_en, DROP COLUMN IF EXISTS description_en;
ALTER TABLE mission_templates DROP COLUMN IF EXISTS name_en, DROP COLUMN IF EXISTS description_en;
ALTER TABLE shop_items DROP COLUMN IF EXISTS name_en, DROP COLUMN IF EXISTS description_en;
ALTER TABLE levels DROP COLUMN IF EXISTS title_en;
ALTER TABLE user_daily_missions DROP COLUMN IF EXISTS name_en, DROP COLUMN IF EXISTS description_en;
ALTER TABLE user_level_ups DROP COLUMN IF EXISTS title_en;
ALTER TABLE coin_transactions DROP COLUMN IF EXISTS description_en;
