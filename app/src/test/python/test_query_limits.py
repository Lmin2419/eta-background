"""Run from the repository root. Check Room queries against the frozen v40 schema."""
from pathlib import Path
import json
import re
import sqlite3
import unittest

ROOT = Path("app/src/main/kotlin/io/github/mangi/eta")
DOC = Path("etax/design/36/2-6.md")
DDL = json.loads(next(Path("app/schemas").glob("*/40.json")).read_text())["database"]["entities"]


def queries():
    for f in sorted((ROOT / "data/db").glob("*Dao.kt")):
        sql = f.read_text()
        for hit in re.finditer(r'SELECT \* FROM .*?\bfun (\w+)\(', sql, re.S):
            name = hit[1]
            statement = hit[0].split('")')[0].split('",')[0]
            yield name, re.sub(r'"\s*\+\s*"', '', statement).rstrip('"')


class QueryLimits(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        for table in DDL:
            for definition in [table, *table.get("indices", [])]:
                self.db.execute(definition["createSql"].replace("${TABLE_NAME}", table["tableName"]))

    def test_all_selects_are_reviewed_and_executable(self):
        catalog = DOC.read_text()
        records = list(queries())
        self.assertEqual(46, len(records))
        for name, sql in records:
            with self.subTest(name=name):
                self.assertIn("| `" + name + "` |", catalog)
                self.db.execute("EXPLAIN QUERY PLAN " + sql, {n: 0 for n in re.findall(r":(\w+)", sql)})
        for name in ("allMessageRowsPage", "conversationEntityRowsPage", "contextCheckpointRowsPage", "messageRowsBefore",
                     "messageRowsPage", "legacyMessageRowsPage", "branchMessageRows", "observeRuns", "listRuns", "textChunks"):
            self.assertIn("LIMIT :limit", dict(records)[name])
        for path, token in [("data/repository/EtaBackupRepository.kt", "EXPORT_PAGE_SIZE = 64"),
                            ("data/repository/ConversationBranchRepository.kt", "PAGE_SIZE = 128"),
                            ("ui/app/AgentConversationStore.kt", "MESSAGE_LOAD_PAGE_SIZE = 128")]:
            self.assertIn(token, (ROOT / path).read_text())

    def test_archive_keyset_pages_have_no_duplicates_or_gaps(self):
        sql = dict(queries())["archivedEventRowsPage"]
        keys = [-2147483648] + [i * 7 for i in range(3000)] + [2147483647]
        for owner in ("a", "b"):
            self.db.executemany("INSERT INTO runtime_archive_events(archive_run_id,sort_index,event_json) VALUES (?,?,?)",
                                ((owner, k, "{}") for k in reversed(keys)))
        rows = []
        after = -(2 ** 63)
        while True:
            page = self.db.execute(sql, {"archiveRunId": "a", "after": after}).fetchall()
            self.assertLessEqual(len(page), 32)
            if not page:
                break
            self.assertGreater(page[0][2], after)
            self.assertTrue(all(row[1] == "a" for row in page))
            rows.extend(row[2] for row in page)
            after = rows[-1]
        self.assertEqual(keys, rows)


if __name__ == "__main__":
    unittest.main()
