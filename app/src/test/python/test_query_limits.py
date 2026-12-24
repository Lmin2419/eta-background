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

    def test_row_counts_at_and_above_page_boundaries(self):
        # Ten rows beyond the largest requested page. Fill every required column from the exported
        # DDL so a changed predicate, accidental cap or unbounded query changes the result.
        params = dict(table="demo", owner="demo", field="demo", offset=0, limit=128, id="main",
                      conversationId="demo", after=-1, through=138, before=138, toolName="offline",
                      projectId="main", providerId="demo", runId="main", archiveRunId="main",
                      taskId="demo", nowMs=200, sessionScopeKey="demo", subagentId="main")
        single = set("characterRow personaRow latestUserMessageWithImagesRow latestSuccessfulToolMessageRow "
                     "contextCheckpointRow state serverRowById projectById providerById ownedResultRow "
                     "runtimeResultRow archivedRunRow observeTask getTask nextEnabledTask getRun findRow".split())
        schemas = {table["tableName"]: table for table in DDL}
        for name, sql in queries():
            with self.subTest(name=name):
                table = sql.split()[3]
                schema = schemas[table]
                fields = [field["columnName"] for field in schema["fields"]]
                keys = schema["primaryKey"]["columnNames"]
                def make_row(i):
                    identifier = "main" if i == 0 else f"other-{i}"
                    values = {key: identifier for key in keys}
                    values.update(sort_index=i, chunk_index=i, type="tool" if "tool_name =" in sql else "user",
                                  status="running", tool_name="offline", tool_status="Success", images_json="[{}]",
                                  enabled=1, next_run_at=i, owner_id="demo", owner_table="demo", field="demo",
                                  session_scope_key="demo", subagent_id=identifier)
                    if table == "runtime_archive_events":
                        values.update(id=i + 1, archive_run_id="main")
                    return tuple(values.get(field, "demo") for field in fields)

                self.db.execute("DELETE FROM " + table)
                self.db.executemany("INSERT INTO " + table + " VALUES (" + ",".join("?" for _ in fields) + ")",
                                    (make_row(i) for i in range(138)))
                expected = 1 if name in single else 32 if name == "archivedEventRowsPage" else 128 if ":limit" in sql else 138
                bindings = params.copy()
                if table == "scheduled_tasks":
                    bindings["taskId"] = "main"
                if table == "conversation_context_checkpoints":
                    bindings["conversationId"] = "main"
                self.assertEqual(len(self.db.execute(sql, bindings).fetchall()), expected)
                if ":limit" in sql:
                    self.assertEqual(len(self.db.execute(sql, {**bindings, "limit": 3}).fetchall()), 3)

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
