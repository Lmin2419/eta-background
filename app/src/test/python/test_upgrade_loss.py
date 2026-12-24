"""Offline migration interruption test with disposable Linux SQLite files, from the repo root.

Run python3 app/src/test/python/test_upgrade_loss.py. Only this script's child exits.
Exercise the production ALTER statement, not an emulation of Android lifecycle.
"""
import json
import os
from pathlib import Path
import re
import sqlite3
import subprocess
import sys
import tempfile
import unittest

ROOT = Path.cwd()
SCHEMA = json.loads(next(ROOT.glob("app/schemas/*/40.json")).read_text())["database"]
SOURCE = (ROOT / "app/src/main/kotlin/io/github/mangi/eta/data/db/EtaDatabase.kt").read_text()
ALTER, = re.findall(r'db\.execSQL\("(ALTER TABLE provider_models ADD COLUMN max_output_tokens_override INTEGER)"\)', SOURCE)
COLUMN = "max_output_tokens_override"


def bootstrap(db):
    db.execute("PRAGMA foreign_keys=ON")
    for table in SCHEMA["entities"]:
        name = table["tableName"]
        if name not in ("model_providers", "provider_models"):
            continue
        sql = table["createSql"].replace("${TABLE_NAME}", name)
        if name == "provider_models":
            sql = sql.replace(", `" + COLUMN + "` INTEGER", "")
        db.execute(sql)
        for index in table.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", name))
    db.execute("""INSERT INTO model_providers
        (id,type,name,base_url,api_key,is_enabled,is_built_in,sort_order,custom_headers_json,
        custom_body_json,created_at,endpoint_mode,anthropic_version)
        VALUES ('fixture','demo','offline','','',1,0,0,'{}','{}',0,'','')""")
    db.executemany("""INSERT INTO provider_models
        (id,provider_id,model_id,display_name,is_enabled,is_built_in,sort_order,max_output_tokens,
         input_modalities_json,output_modalities_json,custom_headers_json,custom_body_json,source,created_at)
        VALUES (?, 'fixture', ?, 'sample', 1, 0, ?, 8192, '[]','[]','{}','{}','demo',0)""",
        [(str(i), str(i), i) for i in range(512)])
    db.execute("PRAGMA user_version=39")
    db.commit()


def interrupted(path, point):
    db = sqlite3.connect(path)
    db.execute("PRAGMA cache_size=4")
    db.execute("BEGIN IMMEDIATE")
    db.execute(ALTER)
    # Force page writes during the transaction so rollback is observable after a lost writer.
    db.execute("UPDATE provider_models SET max_output_tokens_override=1")
    db.execute("PRAGMA user_version=40")
    if point == "committed":
        db.commit()
    os._exit(36)  # no close, no interpreter cleanup


class InterruptedUpgrade(unittest.TestCase):
    def test_process_exits_before_and_after_commit(self):
        for journal in ("delete", "wal"):
            for point in ("pending", "committed"):
                with self.subTest(journal=journal, point=point), tempfile.TemporaryDirectory() as tmp:
                    path = Path(tmp) / "fixture.db"
                    db = sqlite3.connect(path)
                    self.assertEqual(db.execute("PRAGMA journal_mode=" + journal).fetchone(), (journal,))
                    bootstrap(db)
                    key = "SELECT id, provider_id, model_id, sort_order, max_output_tokens FROM provider_models ORDER BY id"
                    expected = db.execute(key).fetchall()
                    db.close()
                    result = subprocess.run([sys.executable, __file__, "--child", path, point], timeout=30)
                    self.assertEqual(result.returncode, 36)
                    db = sqlite3.connect(path)
                    try:
                        committed = point == "committed"
                        self.assertEqual(db.execute("PRAGMA user_version").fetchone(), (40 if committed else 39,))
                        self.assertEqual(committed, COLUMN in [c[1] for c in db.execute("PRAGMA table_info(provider_models)")])
                        if not committed:
                            db.execute("BEGIN IMMEDIATE")
                            db.execute(ALTER)
                            db.execute("PRAGMA user_version=40")
                            db.commit()
                        self.assertEqual(db.execute("PRAGMA user_version").fetchone(), (40,))
                        self.assertEqual(db.execute(key).fetchall(), expected)
                        self.assertEqual(db.execute("SELECT DISTINCT max_output_tokens_override FROM provider_models").fetchall(),
                                         [(1 if committed else None,)])
                        self.assertEqual(db.execute("PRAGMA integrity_check").fetchone(), ("ok",))
                        self.assertEqual(db.execute("PRAGMA foreign_key_check").fetchall(), [])
                    finally:
                        db.close()


if __name__ == "__main__":
    if len(sys.argv) == 4 and sys.argv[1] == "--child":
        interrupted(*sys.argv[2:])
    else:
        unittest.main()
