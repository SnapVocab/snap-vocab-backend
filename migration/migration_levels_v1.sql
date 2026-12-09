-- Level system v1: 50 levels with rewards, LEVEL_REWARD coin source, user_level_ups. Idempotent (MariaDB 10.11).
-- Curve "Vừa": going from level k-1 to k costs 50 + 30·(k-2) XP (level 10 = 1,530 XP, level 50 = 37,730 XP).
-- Each level-up pays 20 + 5·k Coin; milestones 5/10/15/20/30/40/50 add a Shop item (or half its price in Coin
-- when the learner cannot receive it). Same values as LevelCatalog.java, which seeds an empty table on startup.
--
-- Run BEFORE starting a backend with this version: ddl-auto=update cannot widen the source_type ENUM, and a
-- level-up writes a LEVEL_REWARD ledger row inside the XP award transaction.
--
-- Rollback (only after rolling the backend back):
--   DROP TABLE IF EXISTS user_level_ups;
--   DELETE FROM coin_transactions WHERE source_type = 'LEVEL_REWARD';   -- after reversing the coin it paid
--   ALTER TABLE coin_transactions MODIFY source_type
--       ENUM('ADMIN_ADJUSTMENT','BADGE_REWARD','MISSION_REWARD','SHOP_PURCHASE') NOT NULL;
--   ALTER TABLE levels DROP COLUMN reward_coin, DROP COLUMN reward_item_code, DROP COLUMN reward_item_fallback_coin;

-- 1) Reward columns on levels.
ALTER TABLE levels
    ADD COLUMN IF NOT EXISTS reward_coin               INT         NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS reward_item_code          VARCHAR(64) NULL,
    ADD COLUMN IF NOT EXISTS reward_item_fallback_coin INT         NOT NULL DEFAULT 0;

-- 2) The 50 levels. Existing rows (matched by level_number) are left as they are, so edited values survive a re-run.
INSERT IGNORE INTO levels (level_number, required_exp, title, reward_coin, reward_item_code, reward_item_fallback_coin)
VALUES
    (1, 0, 'Tân binh', 0, NULL, 0),
    (2, 50, 'Tân binh', 30, NULL, 0),
    (3, 130, 'Tân binh', 35, NULL, 0),
    (4, 240, 'Tân binh', 40, NULL, 0),
    (5, 380, 'Người học chăm', 45, 'STREAK_FREEZE', 100),
    (6, 550, 'Người học chăm', 50, NULL, 0),
    (7, 750, 'Người học chăm', 55, NULL, 0),
    (8, 980, 'Người học chăm', 60, NULL, 0),
    (9, 1240, 'Người học chăm', 65, NULL, 0),
    (10, 1530, 'Thợ săn từ vựng', 70, 'FRAME_BRONZE_LEARNER', 175),
    (11, 1850, 'Thợ săn từ vựng', 75, NULL, 0),
    (12, 2200, 'Thợ săn từ vựng', 80, NULL, 0),
    (13, 2580, 'Thợ săn từ vựng', 85, NULL, 0),
    (14, 2990, 'Thợ săn từ vựng', 90, NULL, 0),
    (15, 3430, 'Nhà thám hiểm', 95, 'XP_BOOSTER_X2_60M', 90),
    (16, 3900, 'Nhà thám hiểm', 100, NULL, 0),
    (17, 4400, 'Nhà thám hiểm', 105, NULL, 0),
    (18, 4930, 'Nhà thám hiểm', 110, NULL, 0),
    (19, 5490, 'Nhà thám hiểm', 115, NULL, 0),
    (20, 6080, 'Bậc thầy từ vựng', 120, 'FRAME_SILVER_SCHOLAR', 300),
    (21, 6700, 'Bậc thầy từ vựng', 125, NULL, 0),
    (22, 7350, 'Bậc thầy từ vựng', 130, NULL, 0),
    (23, 8030, 'Bậc thầy từ vựng', 135, NULL, 0),
    (24, 8740, 'Bậc thầy từ vựng', 140, NULL, 0),
    (25, 9480, 'Bậc thầy từ vựng', 145, NULL, 0),
    (26, 10250, 'Bậc thầy từ vựng', 150, NULL, 0),
    (27, 11050, 'Bậc thầy từ vựng', 155, NULL, 0),
    (28, 11880, 'Bậc thầy từ vựng', 160, NULL, 0),
    (29, 12740, 'Bậc thầy từ vựng', 165, NULL, 0),
    (30, 13630, 'Hiền triết', 170, 'FRAME_GOLDEN_WORDSMITH', 475),
    (31, 14550, 'Hiền triết', 175, NULL, 0),
    (32, 15500, 'Hiền triết', 180, NULL, 0),
    (33, 16480, 'Hiền triết', 185, NULL, 0),
    (34, 17490, 'Hiền triết', 190, NULL, 0),
    (35, 18530, 'Hiền triết', 195, NULL, 0),
    (36, 19600, 'Hiền triết', 200, NULL, 0),
    (37, 20700, 'Hiền triết', 205, NULL, 0),
    (38, 21830, 'Hiền triết', 210, NULL, 0),
    (39, 22990, 'Hiền triết', 215, NULL, 0),
    (40, 24180, 'Huyền thoại', 220, 'FRAME_SPACE_DREAMER', 550),
    (41, 25400, 'Huyền thoại', 225, NULL, 0),
    (42, 26650, 'Huyền thoại', 230, NULL, 0),
    (43, 27930, 'Huyền thoại', 235, NULL, 0),
    (44, 29240, 'Huyền thoại', 240, NULL, 0),
    (45, 30580, 'Huyền thoại', 245, NULL, 0),
    (46, 31950, 'Huyền thoại', 250, NULL, 0),
    (47, 33350, 'Huyền thoại', 255, NULL, 0),
    (48, 34780, 'Huyền thoại', 260, NULL, 0),
    (49, 36240, 'Huyền thoại', 265, NULL, 0),
    (50, 37730, 'Huyền thoại', 270, 'FRAME_LEGENDARY', 750);

-- 3) New coin source. MODIFY keeps every existing value, so no row changes.
ALTER TABLE coin_transactions MODIFY source_type
    ENUM('ADMIN_ADJUSTMENT','BADGE_REWARD','MISSION_REWARD','SHOP_PURCHASE','LEVEL_REWARD') NOT NULL;

-- 4) Levels reached by gaining XP and what each paid. One row per learner and level: a level is never paid twice.
--    Levels a learner already had before this migration get no row (no backfill, no popup).
CREATE TABLE IF NOT EXISTS user_level_ups (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    user_id              BIGINT       NOT NULL,
    level_number         INT          NOT NULL,
    title                VARCHAR(100) NULL,
    reward_coin          INT          NOT NULL,
    reward_item_code     VARCHAR(64)  NULL,
    reward_item_granted  INT          NOT NULL,
    reward_fallback_coin BIGINT       NOT NULL,
    seen_at              DATETIME(6)  NULL,
    created_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_user_level_ups_level UNIQUE (user_id, level_number),
    INDEX idx_user_level_ups_unseen (user_id, seen_at),
    CONSTRAINT fk_user_level_ups_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
