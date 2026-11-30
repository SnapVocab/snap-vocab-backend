-- Collection sharing by code ("SV-K7QM-4XPA"). Idempotent (MariaDB).
-- ddl-auto=update creates the same tables on a dev database; this file is for databases without it.
-- Additive only: older backends ignore both tables.
--
-- Rollback:
--   DROP TABLE IF EXISTS collection_imports;
--   DROP TABLE IF EXISTS collection_shares;

-- 1) One row per code. Turning sharing off sets active = 0; turning it on again inserts a new row with a new code.
CREATE TABLE IF NOT EXISTS collection_shares (
    id             BIGINT      NOT NULL AUTO_INCREMENT,
    collection_id  BIGINT      NOT NULL,
    code           VARCHAR(16) NOT NULL,
    include_images BIT(1)      NOT NULL,
    active         BIT(1)      NOT NULL,
    import_count   INT         NOT NULL,
    revoked_at     DATETIME(6) NULL,
    created_at     DATETIME(6) NOT NULL,
    updated_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_collection_shares_code UNIQUE (code),
    INDEX idx_collection_shares_collection (collection_id, active),
    CONSTRAINT fk_collection_shares_collection FOREIGN KEY (collection_id) REFERENCES collections (id) ON DELETE CASCADE
);

-- 2) Who took a copy of what. Collection ids are plain columns: deleting either collection must not be blocked.
CREATE TABLE IF NOT EXISTS collection_imports (
    id                     BIGINT      NOT NULL AUTO_INCREMENT,
    user_id                BIGINT      NOT NULL,
    share_id               BIGINT      NOT NULL,
    source_collection_id   BIGINT      NOT NULL,
    imported_collection_id BIGINT      NOT NULL,
    created_at             DATETIME(6) NOT NULL,
    updated_at             DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_collection_imports_user_source (user_id, source_collection_id),
    CONSTRAINT fk_collection_imports_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
