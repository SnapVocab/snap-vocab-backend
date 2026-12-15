-- ============================================================================
-- ROLLBACK: migration_daily_mission_invariant_v3.sql — trả dm_assert_catalog_invariant() về bản triggers_v2
-- (chỉ đếm 5 trigger cũ, PD-DM-13). Chỉ thay procedure; không đổi bảng, không đổi dữ liệu.
-- ============================================================================

DROP PROCEDURE IF EXISTS `dm_assert_catalog_invariant`;

DELIMITER //
CREATE PROCEDURE `dm_assert_catalog_invariant`()
BEGIN
    DECLARE core_count INT;
    DECLARE slot5_count INT;
    SELECT COALESCE(SUM(`category` IN ('SCAN', 'VOCABULARY', 'FLASHCARD', 'SRS', 'QUIZ')), 0),
           COALESCE(SUM(`category` IN ('RETENTION', 'SHOP')), 0)
      INTO core_count, slot5_count
      FROM `mission_templates`
     WHERE `is_active` = 1 AND `eligibility_rule` = 'NONE'
       AND `trigger_event` IN ('QUIZ_COMPLETED', 'LEARNING_ACTIVITY_RECORDED', 'TOPIC_ITEM_CREATED',
                               'SHOP_ITEM_PURCHASED', 'BOOSTER_USED');
    IF NOT (core_count >= 4 AND (slot5_count >= 1 OR core_count >= 5)) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'MISSION_POOL_INSUFFICIENT: active catalog violates daily_mission.md 4.2 invariant';
    END IF;
END//
DELIMITER ;
