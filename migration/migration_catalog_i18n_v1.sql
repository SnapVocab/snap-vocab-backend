-- English twins of learner-facing catalog copy (BL-01, PO 2026-12-14: option B).
-- The app sends Accept-Language; the backend returns *_en when it is set and the learner chose English,
-- otherwise the Vietnamese column, exactly as before. Admin edits both from the Admin forms.
--
-- MariaDB only (ADD COLUMN IF NOT EXISTS); prod and the local :3307 container are MariaDB.
-- Safe to run again: columns are added once and English is only written where it is still NULL,
-- so it never overwrites an admin's edit. Run before starting the new backend.
-- Rollback: migration_catalog_i18n_v1_rollback.sql.

ALTER TABLE badges ADD COLUMN IF NOT EXISTS name_en VARCHAR(100) NULL AFTER description,
    ADD COLUMN IF NOT EXISTS description_en VARCHAR(255) NULL AFTER name_en;
ALTER TABLE mission_templates ADD COLUMN IF NOT EXISTS name_en VARCHAR(100) NULL AFTER description,
    ADD COLUMN IF NOT EXISTS description_en VARCHAR(255) NULL AFTER name_en;
ALTER TABLE shop_items ADD COLUMN IF NOT EXISTS name_en VARCHAR(100) NULL AFTER description,
    ADD COLUMN IF NOT EXISTS description_en VARCHAR(500) NULL AFTER name_en;
ALTER TABLE levels ADD COLUMN IF NOT EXISTS title_en VARCHAR(100) NULL AFTER title;
-- Snapshots taken when a mission is assigned, a level is reached or Coin moves.
ALTER TABLE user_daily_missions ADD COLUMN IF NOT EXISTS name_en VARCHAR(100) NULL AFTER description,
    ADD COLUMN IF NOT EXISTS description_en VARCHAR(255) NULL AFTER name_en;
ALTER TABLE user_level_ups ADD COLUMN IF NOT EXISTS title_en VARCHAR(100) NULL AFTER title;
ALTER TABLE coin_transactions ADD COLUMN IF NOT EXISTS description_en VARCHAR(255) NULL AFTER description;

START TRANSACTION;

-- badges
UPDATE badges SET name_en = 'One Steady Week', description_en = 'Study (quiz, review cards or save scanned words) 7 days in an unbroken streak'
    WHERE code = 'STREAK_7' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'A Month Without a Break', description_en = 'Study (quiz, review cards or save scanned words) 30 days in an unbroken streak'
    WHERE code = 'STREAK_30' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Hundred-Day Grit', description_en = 'Study (quiz, review cards or save scanned words) 100 days in an unbroken streak'
    WHERE code = 'STREAK_100' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'First Quiz', description_en = 'Complete 1 quiz'
    WHERE code = 'QUIZ_1' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Quiz Regular', description_en = 'Complete 10 quizzes'
    WHERE code = 'QUIZ_10' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Quiz Warrior', description_en = 'Complete 50 quizzes'
    WHERE code = 'QUIZ_50' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Perfect Score', description_en = 'Get every question (or every pair) right in 1 quiz'
    WHERE code = 'PERFECT_1' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Ten Perfect Scores', description_en = 'Get a perfect score 10 times (every question or pair right in a quiz)'
    WHERE code = 'PERFECT_10' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Fifty Perfect Scores', description_en = 'Get a perfect score 50 times (every question or pair right in a quiz)'
    WHERE code = 'PERFECT_50' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'First Ten Words', description_en = 'Add 10 different words to your collection yourself'
    WHERE code = 'WORDS_10' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Hundred-Word Hoard', description_en = 'Add 100 different words to your collection yourself'
    WHERE code = 'WORDS_100' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Living Library', description_en = 'Add 500 different words to your collection yourself'
    WHERE code = 'WORDS_500' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Speaking Up', description_en = 'Pass pronunciation practice (≥ 75%) 5 times with AI Speech'
    WHERE code = 'PRON_5' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Clear Voice', description_en = 'Pass pronunciation practice (≥ 75%) 30 times with AI Speech'
    WHERE code = 'PRON_30' AND name_en IS NULL AND description_en IS NULL;
UPDATE badges SET name_en = 'Pronunciation Master', description_en = 'Pass pronunciation practice (≥ 75%) 100 times with AI Speech'
    WHERE code = 'PRON_100' AND name_en IS NULL AND description_en IS NULL;

-- mission_templates
UPDATE mission_templates SET name_en = 'Word Collector', description_en = 'Add 5 new words with meanings'
    WHERE code = 'ADD_5_WORDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Super Memory', description_en = 'Complete 1 quiz with ≥ 80% accuracy'
    WHERE code = 'QUIZ_SCORE_80' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Two Short Quizzes', description_en = 'Complete 2 five-question quizzes'
    WHERE code = 'FINISH_2_SHORT_QUIZZES' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Perfect Short Quiz', description_en = 'Score 100% on a five-question quiz'
    WHERE code = 'PERFECT_MINI_QUIZ' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Keep the Flame', description_en = 'Do at least 1 study activity today'
    WHERE code = 'KEEP_DAILY_STREAK' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Speed Boost', description_en = 'Activate 1 XP Booster'
    WHERE code = 'USE_XP_BOOSTER' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Visit the Shop', description_en = 'Buy 1 item in the Shop'
    WHERE code = 'BUY_SHOP_ITEM' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Daily Card Flip', description_en = 'Study or review 5 cards'
    WHERE code = 'STUDY_5_CARDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Photo Word Hunt', description_en = 'Save 3 words from photos you scanned'
    WHERE code = 'SCAN_SAVE_3_WORDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'A Few New Words', description_en = 'Add 3 new words with meanings'
    WHERE code = 'ADD_3_WORDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Photo Hunter', description_en = 'Save 5 words from photos you scanned'
    WHERE code = 'SCAN_SAVE_5_WORDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Diligent Reviewer', description_en = 'Study or review 10 cards'
    WHERE code = 'STUDY_10_CARDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Daily Voice Practice', description_en = 'Practice pronouncing 5 words at ≥ 70%'
    WHERE code = 'PRONUNCIATION_5_WORDS' AND name_en IS NULL AND description_en IS NULL;
UPDATE mission_templates SET name_en = 'Native-Like', description_en = 'Score ≥ 85% on 3 pronunciation attempts'
    WHERE code = 'PRONUNCIATION_GOOD_3' AND name_en IS NULL AND description_en IS NULL;

-- shop_items
UPDATE shop_items SET name_en = 'Double XP (30 min)', description_en = 'Doubles the XP (experience points) you earn from quizzes and flashcard reviews for 30 minutes.'
    WHERE code = 'XP_BOOSTER_X2_30M' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Double XP (15 min)', description_en = 'Doubles the XP (experience points) you earn from quizzes and flashcard reviews for 15 minutes. Good for a quick session.'
    WHERE code = 'XP_BOOSTER_X2_15M' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Double XP (60 min)', description_en = 'Doubles the XP (experience points) you earn from quizzes and flashcard reviews for 60 minutes. Made for a deep study session.'
    WHERE code = 'XP_BOOSTER_X2_60M' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Streak Freeze', description_en = 'Automatically protects your study streak when you miss a day. Holds up to 2.'
    WHERE code = 'STREAK_FREEZE' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Bronze Pathfinder', description_en = 'A finely carved wooden ring dotted with bronze stars, fresh green vines and an open book that starts the journey of knowledge.'
    WHERE code = 'FRAME_BRONZE_LEARNER' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Nature Explorer', description_en = 'Lively vines hug young branches, lush green leaves and pure white flowers reaching up in the early morning.'
    WHERE code = 'FRAME_NATURE_EXPLORER' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Silver Scholar', description_en = 'A gleaming platinum frame set with sapphire crystals and the ancient scrolls of persistent scholars.'
    WHERE code = 'FRAME_SILVER_SCHOLAR' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Spring Cherry Blossom', description_en = 'Gentle spring sakura branches with blooming pink petals that bring a sense of calm and ease.'
    WHERE code = 'FRAME_CHERRY_BLOSSOM' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Ocean Voyager', description_en = 'Rolling blue waves with cool sea foam and a sturdy sailboat crossing the ocean of knowledge.'
    WHERE code = 'FRAME_OCEAN_VOYAGER' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Undying Flame', description_en = 'A blazing flame of passion that keeps your streak alive every day, with a playful wink from the mascot Snapy.'
    WHERE code = 'FRAME_FIRE_STREAK' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Studious Night Owl', description_en = 'A magical night sky full of twinkling stars, a golden crescent moon and little Snapy fast asleep on a soft cloud.'
    WHERE code = 'FRAME_NIGHT_OWL' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Golden Master', description_en = 'A brilliant golden royal crown, wings of glory and a red velvet ribbon for those who master their vocabulary.'
    WHERE code = 'FRAME_GOLDEN_WORDSMITH' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Space Dream', description_en = 'A deep violet galaxy, a rocket launching into space and a ring of bright planets.'
    WHERE code = 'FRAME_SPACE_DREAMER' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Timeless Legend', description_en = 'The ultimate symbol of achievement: divine golden wings around an eternal blue crystal diamond.'
    WHERE code = 'FRAME_LEGENDARY' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Vintage Travel card frame', description_en = 'A card frame in a classic travel style.'
    WHERE code = 'CARD_FRAME_VINTAGE_TRAVEL' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Sakura Garden card frame', description_en = 'A card frame with a cherry blossom garden.'
    WHERE code = 'CARD_FRAME_SAKURA_GARDEN' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Rainy Window card frame', description_en = 'A card frame with a window on a rainy day.'
    WHERE code = 'CARD_FRAME_RAINY_WINDOW' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Cozy Cafe card frame', description_en = 'A card frame with a warm coffee shop.'
    WHERE code = 'CARD_FRAME_COZY_CAFE' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Ocean Memories card frame', description_en = 'A card frame with memories of the blue sea.'
    WHERE code = 'CARD_FRAME_OCEAN_MEMORIES' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Moonlit City card frame', description_en = 'A card frame with a city under the moonlight.'
    WHERE code = 'CARD_FRAME_MOONLIT_CITY' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Silver Headphones card frame', description_en = 'A card frame with silver headphones.'
    WHERE code = 'CARD_FRAME_SILVER_HEADPHONES' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Newspaper Film card frame', description_en = 'A card frame with old newspapers and film.'
    WHERE code = 'CARD_FRAME_NEWSPAPER_FILM' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Pink Tulips card frame', description_en = 'A card frame with pink tulips.'
    WHERE code = 'CARD_FRAME_PINK_TULIPS' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Hundred-Day Flame Frame', description_en = 'Reward for the Hundred-Day Grit badge'
    WHERE code = 'BADGE_FRAME_STREAK_100' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Quiz Warrior Frame', description_en = 'Reward for the Quiz Warrior badge'
    WHERE code = 'BADGE_FRAME_QUIZ_50' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Perfect Bullseye Frame', description_en = 'Reward for the Fifty Perfect Scores badge'
    WHERE code = 'BADGE_FRAME_PERFECT_50' AND name_en IS NULL AND description_en IS NULL;
UPDATE shop_items SET name_en = 'Living Library Frame', description_en = 'Reward for the Living Library badge'
    WHERE code = 'BADGE_FRAME_WORDS_500' AND name_en IS NULL AND description_en IS NULL;

-- levels: one English title per Vietnamese tier title
UPDATE levels SET title_en = 'Rookie' WHERE title = 'Tân binh' AND title_en IS NULL;
UPDATE levels SET title_en = 'Diligent Learner' WHERE title = 'Người học chăm' AND title_en IS NULL;
UPDATE levels SET title_en = 'Word Hunter' WHERE title = 'Thợ săn từ vựng' AND title_en IS NULL;
UPDATE levels SET title_en = 'Explorer' WHERE title = 'Nhà thám hiểm' AND title_en IS NULL;
UPDATE levels SET title_en = 'Word Master' WHERE title = 'Bậc thầy từ vựng' AND title_en IS NULL;
UPDATE levels SET title_en = 'Sage' WHERE title = 'Hiền triết' AND title_en IS NULL;
UPDATE levels SET title_en = 'Legend' WHERE title = 'Huyền thoại' AND title_en IS NULL;

-- Backfill snapshots whose Vietnamese still equals the catalog row (explicit COLLATE: prod mixes collations).
UPDATE user_daily_missions m JOIN mission_templates t ON t.id = m.mission_template_id
    SET m.name_en = t.name_en, m.description_en = t.description_en
    WHERE m.name_en IS NULL AND m.name COLLATE utf8mb4_unicode_ci = t.name COLLATE utf8mb4_unicode_ci
      AND m.description COLLATE utf8mb4_unicode_ci = t.description COLLATE utf8mb4_unicode_ci;
UPDATE user_level_ups u JOIN levels l ON l.level_number = u.level_number
    SET u.title_en = l.title_en
    WHERE u.title_en IS NULL AND u.title COLLATE utf8mb4_unicode_ci = l.title COLLATE utf8mb4_unicode_ci;
-- A ledger description is the catalog name at the time it was paid (level rewards: "Lên cấp N").
UPDATE coin_transactions c JOIN shop_items x
    ON c.description COLLATE utf8mb4_unicode_ci = x.name COLLATE utf8mb4_unicode_ci
    SET c.description_en = x.name_en WHERE c.description_en IS NULL AND x.name_en IS NOT NULL;
UPDATE coin_transactions c JOIN mission_templates x
    ON c.description COLLATE utf8mb4_unicode_ci = x.name COLLATE utf8mb4_unicode_ci
    SET c.description_en = x.name_en WHERE c.description_en IS NULL AND x.name_en IS NOT NULL;
UPDATE coin_transactions c JOIN badges x
    ON c.description COLLATE utf8mb4_unicode_ci = x.name COLLATE utf8mb4_unicode_ci
    SET c.description_en = x.name_en WHERE c.description_en IS NULL AND x.name_en IS NOT NULL;
UPDATE coin_transactions SET description_en = CONCAT('Level ', SUBSTRING(description, 9), ' reward')
    WHERE description_en IS NULL AND source_type = 'LEVEL_REWARD' AND description LIKE 'Lên cấp %';

COMMIT;
