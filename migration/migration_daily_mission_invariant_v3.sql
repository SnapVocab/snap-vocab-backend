-- ============================================================================
-- SNAPVOCAB DATABASE MIGRATION: DAILY MISSION — invariant catalog đếm mọi trigger (bỏ PD-DM-13)
-- ============================================================================
-- Traceability: docs/decisions/daily_mission.md §4.2; MissionTracker.satisfiesInvariant (2026-12-10).
--
-- Mục đích: định nghĩa lại dm_assert_catalog_invariant() cho khớp backend sau khi bỏ header X-Mission-Triggers:
--   - Đếm mọi template active có eligibility_rule = 'NONE', không còn lọc 5 trigger cũ.
--   - Core = mọi category trừ RETENTION/SHOP (như MissionCategory.isCore); bản v2 thiếu PRONUNCIATION.
-- Chỉ thay procedure; không đổi bảng, không đổi dữ liệu. Idempotent.
-- Chạy SAU migration_daily_mission_triggers_v2.sql. Hoàn tác: migration_daily_mission_invariant_v3_rollback.sql.
-- ============================================================================

DROP PROCEDURE IF EXISTS `dm_assert_catalog_invariant`;

DELIMITER //
CREATE PROCEDURE `dm_assert_catalog_invariant`()
BEGIN
    DECLARE core_count INT;
    DECLARE slot5_count INT;
    SELECT COALESCE(SUM(`category` NOT IN ('RETENTION', 'SHOP')), 0),
           COALESCE(SUM(`category` IN ('RETENTION', 'SHOP')), 0)
      INTO core_count, slot5_count
      FROM `mission_templates`
     WHERE `is_active` = 1 AND `eligibility_rule` = 'NONE';
    IF NOT (core_count >= 4 AND (slot5_count >= 1 OR core_count >= 5)) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'MISSION_POOL_INSUFFICIENT: active catalog violates daily_mission.md 4.2 invariant';
    END IF;
END//
DELIMITER ;

-- Xác minh: catalog hiện tại phải qua invariant mới (lỗi 45000 ở đây nghĩa là catalog đang vi phạm).
CALL `dm_assert_catalog_invariant`();
