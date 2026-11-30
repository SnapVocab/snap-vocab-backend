"""WI-06 check: python ops/dictionary/test_build_meaning_migration.py (from snap-vocab-backend/).

The database part runs only when SNAPVOCAB_MYSQL_CLIENT points at mysql.exe, against the LOCAL test database
snapvocab_it (synthetic "zz-it-" words, removed afterwards). It never touches another database.
"""
import csv
import importlib.util
import io
import os
import pathlib
import subprocess
import unittest

HERE = pathlib.Path(__file__).parent
spec = importlib.util.spec_from_file_location("bmm", HERE / "build-meaning-migration.py")
bmm = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bmm)

R = {"reviewer_1": "a@x", "reviewer_2": "b@x"}


class Rules(unittest.TestCase):
    def test_two_different_reviewers_required(self):
        row = {"label": "wallet", "match_path": "EXACT", "action": "SET_TRANSLATION", "word": "wallet", "translation_vi": "ví"}
        self.assertIn("two reviewers", bmm.validate({**row, "reviewer_1": "a@x"}))
        self.assertIn("different", bmm.validate({**row, "reviewer_1": "a@x", "reviewer_2": "A@X"}))
        self.assertIsNone(bmm.validate({**row, **R}))

    def test_headword_match_is_not_retranslated(self):
        row = {"label": "computer monitor", "match_path": "HEADWORD", "action": "SET_TRANSLATION", "word": "monitor", "translation_vi": "màn hình", **R}
        self.assertIn("ADD_WORD", bmm.validate(row))

    def test_new_word_needs_vietnamese_definition(self):
        row = {"label": "stove", "action": "ADD_WORD", "word": "stove", "translation_vi": "bếp", **R}
        self.assertIn("definition_vi", bmm.validate(row))

    def test_unreviewed_and_skip_rows_write_nothing(self):
        migration, _, migrated, rejected = bmm.build([{"label": "x", "action": ""}, {"label": "y", "action": "SKIP"}], "2026-11-20 00:00:00.000001")
        self.assertEqual((migrated, rejected), ([], []))
        self.assertNotIn("INSERT", migration)

    def test_quotes_are_escaped(self):
        self.assertEqual(bmm.q("it's \\ ok"), "'it''s \\\\ ok'")


MYSQL = os.environ.get("SNAPVOCAB_MYSQL_CLIENT")


@unittest.skipUnless(MYSQL, "set SNAPVOCAB_MYSQL_CLIENT to run against the local test database")
class AgainstLocalTestDatabase(unittest.TestCase):
    DB = ["--host=127.0.0.1", "--port=3306", "--user=root", "--password=123456", "--default-character-set=utf8mb4", "snapvocab_it"]
    AT = "2026-11-20 10:00:00.424242"

    def sql(self, statement, batch=False):
        args = [MYSQL, *self.DB, "-B"] + ([] if batch else ["-N"])
        done = subprocess.run(args, input=statement, capture_output=True, text=True, encoding="utf-8", check=True)
        return done.stdout

    def shown(self, word):
        return self.sql(f"""SELECT COALESCE(
            (SELECT t.translation FROM translations t JOIN words w ON w.id = t.word_id WHERE w.word = '{word}' AND t.lang_code = 'vi' ORDER BY t.id LIMIT 1),
            (SELECT d.definition FROM words w JOIN word_definitions wd ON wd.word_id = w.id JOIN definitions d ON d.id = wd.definition_id
              WHERE w.word = '{word}' AND d.definition_lang = 'vi' ORDER BY wd.id LIMIT 1));""").strip()

    def counts(self):
        return self.sql("""SELECT (SELECT COUNT(*) FROM words WHERE word LIKE 'zz-it-%'),
            (SELECT COUNT(*) FROM translations t JOIN words w ON w.id = t.word_id WHERE w.word LIKE 'zz-it-%'),
            (SELECT COUNT(*) FROM word_definitions wd JOIN words w ON w.id = wd.word_id WHERE w.word LIKE 'zz-it-%');""").split()

    def setUp(self):
        self.tearDown()
        self.sql("""
            INSERT INTO words (created_at, lang_code, word) VALUES (NOW(6), 'en', 'zz-it-wallet'), (NOW(6), 'en', 'zz-it-monitor'), (NOW(6), 'en', 'zz-it-fan');
            INSERT INTO definitions (created_at, definition_lang, definition) VALUES (NOW(6), 'vi', 'Đãy, bị (của người ăn mày).');
            INSERT INTO word_definitions (created_at, word_id, definition_id) SELECT NOW(6), id, LAST_INSERT_ID() FROM words WHERE word = 'zz-it-wallet';
            INSERT INTO definitions (created_at, definition_lang, definition) VALUES (NOW(6), 'vi', 'Trưởng lớp.');
            INSERT INTO word_definitions (created_at, word_id, definition_id) SELECT NOW(6), id, LAST_INSERT_ID() FROM words WHERE word = 'zz-it-monitor';
            INSERT INTO translations (created_at, lang_code, translation, word_id) SELECT NOW(6), 'vi', 'người hâm mộ', id FROM words WHERE word = 'zz-it-fan';
            INSERT INTO scan_detections (has_word, created_at, user_id, reliability, scan_request_id, headword, label) VALUES
              (1, NOW(6), 1, 'HIGH', 'zz-it-1', 'zz-it-wallet', 'zz-it-wallet'),
              (1, NOW(6), 2, 'HIGH', 'zz-it-2', 'zz-it-wallet', 'zz-it-wallet'),
              (1, NOW(6), 1, 'HIGH', 'zz-it-3', 'zz-it-monitor', 'zz-it-computer monitor');""")

    def tearDown(self):
        self.sql("""
            DELETE FROM scan_detections WHERE scan_request_id LIKE 'zz-it-%';
            DELETE t FROM translations t JOIN words w ON w.id = t.word_id WHERE w.word LIKE 'zz-it-%';
            CREATE TEMPORARY TABLE zz_defs AS SELECT wd.definition_id AS id FROM word_definitions wd JOIN words w ON w.id = wd.word_id WHERE w.word LIKE 'zz-it-%';
            DELETE wd FROM word_definitions wd JOIN words w ON w.id = wd.word_id WHERE w.word LIKE 'zz-it-%';
            DELETE FROM definitions WHERE id IN (SELECT id FROM zz_defs);
            DELETE FROM words WHERE word LIKE 'zz-it-%';""")

    def test_export_migrate_twice_and_roll_back(self):
        sheet = self.sql("SET @since = NOW() - INTERVAL 1 DAY; " + (HERE / "export-scan-meaning-review.sql").read_text(encoding="utf-8"), batch=True)
        rows = {r["label"]: r for r in csv.DictReader(io.StringIO(sheet), delimiter="\t") if r["label"].startswith("zz-it-")}
        self.assertEqual((rows["zz-it-wallet"]["match_path"], rows["zz-it-wallet"]["scans"], rows["zz-it-wallet"]["learners"]), ("EXACT", "2", "2"))
        self.assertEqual(rows["zz-it-wallet"]["shown_meaning"], "Đãy, bị (của người ăn mày).")
        self.assertEqual((rows["zz-it-computer monitor"]["match_path"], rows["zz-it-computer monitor"]["matched_word"]), ("HEADWORD", "zz-it-monitor"))

        rows["zz-it-wallet"].update(action="SET_TRANSLATION", word="zz-it-wallet", translation_vi="ví (đựng tiền)", **R)
        rows["zz-it-computer monitor"].update(action="ADD_WORD", word="zz-it-computer monitor", translation_vi="màn hình máy tính",
                                              definition_vi="Màn hình của máy tính.", **R)
        extra = {"label": "zz-it-fan", "match_path": "EXACT", "action": "SET_TRANSLATION", "word": "zz-it-fan", "translation_vi": "cái quạt", **R}
        migration, rollback, migrated, rejected = bmm.build([*rows.values(), extra], self.AT)
        self.assertEqual((len(migrated), rejected), (3, []))

        before = self.counts()
        self.sql(migration)
        after = self.counts()
        self.sql(migration)  # idempotent
        self.assertEqual(self.counts(), after)
        self.assertEqual(self.shown("zz-it-wallet"), "ví (đựng tiền)")
        self.assertEqual(self.shown("zz-it-computer monitor"), "màn hình máy tính")
        self.assertEqual(self.shown("zz-it-monitor"), "Trưởng lớp.")  # the headword keeps its meaning
        self.assertEqual(self.shown("zz-it-fan"), "người hâm mộ")  # an existing translation is never overwritten

        self.sql(rollback)
        self.assertEqual(self.counts(), before)
        self.assertEqual(self.shown("zz-it-wallet"), "Đãy, bị (của người ăn mày).")


if __name__ == "__main__":
    unittest.main()
