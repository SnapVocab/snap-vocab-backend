-- MariaDB 10.11. Manual one-off for the verified 2026-12-25 snapshot only.
-- Default is rollback. Never include in DataInitializer or run with mysql --force.
-- Preserve system content, quiz snapshots, user accounts and all unrelated data.
SET NAMES utf8mb4;
DELIMITER //
BEGIN NOT ATOMIC
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  START TRANSACTION;
  CREATE TEMPORARY TABLE reset_c (id BIGINT PRIMARY KEY) ENGINE=InnoDB;
  CREATE TEMPORARY TABLE reset_t (id BIGINT PRIMARY KEY) ENGINE=InnoDB;
  CREATE TEMPORARY TABLE reset_i (id BIGINT PRIMARY KEY) ENGINE=InnoDB;
  INSERT INTO reset_c SELECT id FROM collections WHERE type='USER' AND owner_id IS NOT NULL AND id<=45 FOR UPDATE;
  INSERT INTO reset_t SELECT t.id FROM topics t JOIN reset_c c ON t.collection_id=c.id FOR UPDATE;
  INSERT INTO reset_i SELECT i.id FROM topic_items i JOIN reset_t t ON i.topic_id=t.id FOR UPDATE;
  IF DATABASE()<>'snapvocab' OR (SELECT COUNT(*) FROM users)<>18
     OR (SELECT COUNT(*) FROM reset_c)<>15 OR (SELECT COUNT(*) FROM reset_t)<>15
     OR (SELECT COUNT(*) FROM reset_i)<>173
     OR (SELECT COUNT(*) FROM fsrs_records f JOIN reset_i i ON f.topic_item_id=i.id)<>74
     OR (SELECT COUNT(*) FROM topic_item_attribute_values v JOIN topic_item_attribute_groups g
         ON g.id=v.group_instance_id JOIN reset_i i ON g.topic_item_id=i.id)<>1302
     OR EXISTS(SELECT 1 FROM topics t JOIN reset_t r ON t.parent_id=r.id WHERE t.id NOT IN (SELECT id FROM reset_t))
  THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unexpected personal data scope or already reset'; END IF;

  UPDATE users u JOIN reset_t t ON u.default_topic_id=t.id SET u.default_topic_id=NULL;
  DELETE x FROM collection_imports x WHERE x.source_collection_id IN (SELECT id FROM reset_c)
    OR x.imported_collection_id IN (SELECT id FROM reset_c);
  DELETE d FROM study_daily_cards d JOIN reset_c c ON c.id=d.collection_id;
  DELETE p FROM study_daily_progress p JOIN reset_c c ON c.id=p.collection_id;
  DELETE f FROM fsrs_records f JOIN reset_i i ON f.topic_item_id=i.id;
  DELETE v FROM topic_item_attribute_values v JOIN topic_item_attribute_groups g ON g.id=v.group_instance_id
    JOIN reset_i i ON g.topic_item_id=i.id;
  DELETE g FROM topic_item_attribute_groups g JOIN reset_i i ON g.topic_item_id=i.id;
  DELETE i FROM topic_items i JOIN reset_i r ON i.id=r.id;
  UPDATE topics t JOIN reset_t r ON t.id=r.id SET t.parent_id=NULL;
  DELETE t FROM topics t JOIN reset_t r ON t.id=r.id;
  DELETE c FROM collections c JOIN reset_c r ON c.id=r.id WHERE c.type='USER';

  INSERT INTO collections(name,translation,type,owner_id,created_at,updated_at)
  SELECT 'Bộ từ của tôi','My Vocabulary','USER',u.id,NOW(6),NOW(6) FROM users u
  WHERE NOT EXISTS(SELECT 1 FROM collections c WHERE c.owner_id=u.id AND c.type='USER');

  IF (SELECT COUNT(*) FROM collections WHERE type='USER')<>18
     OR (SELECT COUNT(DISTINCT owner_id) FROM collections WHERE type='USER' AND name='Bộ từ của tôi')<>18
     OR EXISTS(SELECT 1 FROM topics t JOIN collections c ON c.id=t.collection_id WHERE c.type='USER')
     OR EXISTS(SELECT 1 FROM users WHERE default_topic_id IS NOT NULL)
     OR (SELECT COUNT(*) FROM collections WHERE type='SYSTEM')<>3
     OR (SELECT COUNT(*) FROM topics)<>281 OR (SELECT COUNT(*) FROM topic_items)<>22616
     OR (SELECT COUNT(*) FROM topic_item_attribute_values)<>217230
     OR (SELECT COUNT(*) FROM fsrs_records)<>312
  THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Reset postconditions failed'; END IF;
  IF COALESCE(@confirm_personal_reset,'')='RESET-20261225-15-173' THEN
    COMMIT;
    SELECT 'committed' AS result;
  ELSE
    ROLLBACK;
    SELECT 'verified and rolled back' AS result;
  END IF;
END//
DELIMITER ;
