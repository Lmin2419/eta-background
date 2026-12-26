"""Synthetic declaration/receipt fixtures only; never install or execute an SDK."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("audit", Path(__file__).with_name("audit-transfer-sdk.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

# Minimal synthetic shape, deliberately not the SDK declaration or an actual capability receipt.
DECL = """
declare namespace request {
  namespace agent {
    enum Action { DOWNLOAD = 0, UPLOAD = 1 }
    enum Mode { BACKGROUND = 0, FOREGROUND = 1 }
    enum State { WAITING = 1, RUNNING = 2, RETRYING = 3, PAUSED = 4,
      STOPPED = 5, COMPLETED = 6, FAILED = 7, REMOVED = 8 }
    interface Config { action: Action; mode?: Mode; url: string; saveas?: string;
      retry?: boolean; redirect?: boolean; precise?: boolean; gauge?: boolean; timeout?: Timeout; }
    interface Timeout { connectionTimeout?: number; totalTimeout?: int; }
    interface Progress { index: int; processed: number; sizes: number[]; state: State; }
    interface TaskInfo { tid: string; progress: Progress; reason: string; faults: number;
      tries: number; ctime: long; mtime: long; }
    interface Task { tid: string; start(): Promise<void>; stop(): Promise<void>;
      on(event: 'progress', callback: (progress: Progress) => void): void; }
    function create(context: BaseContext, config: Config): Promise<Task>;
    function show(id: string): Promise<TaskInfo>;
    function remove(id: string): Promise<void>;
  }
}
"""

def write(root, rel, text):
    path = root / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return path

def setup(root):
    write(root, audit.PIN_RECEIPT, f"archive_sha256={audit.ARCHIVE_SHA} verified=true\nets: API 26 platform 26.0.0 version {audit.VERSION}\n")
    write(root, audit.META, json.dumps({"apiVersion": 26, "platformVersion": "26.0.0", "version": audit.VERSION}))
    write(root, audit.DEFAULT, json.dumps({"SysCaps":[audit.CAPABILITY,"synthetic.unrelated"]}))
    write(root, audit.DECLARATION, DECL)

class AuditTests(unittest.TestCase):
    def test_pinned_fixture_reports_declarations_not_guest_runtime(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            setup(root)
            original = {p.relative_to(root): p.read_bytes() for p in root.rglob("*") if p.is_file()}
            result = audit.audit(root)
            self.assertTrue(result["existing_verification_receipt_matches_pin"])
            self.assertTrue(result["sdk_metadata_matches_pin"])
            self.assertTrue(result["default_file_transfer_agent"])
            self.assertTrue(all(value is True for value in result["declaration_checks"].values()))
            self.assertEqual(result["guest_runtime_capability"], "unknown")
            self.assertEqual(result["own_download_source_available"], "unknown")
            self.assertFalse(result["network_or_transfer_run"])
            self.assertNotIn(str(root), json.dumps(result))
            self.assertNotIn("synthetic.unrelated", json.dumps(result))
            self.assertEqual(original, {p.relative_to(root): p.read_bytes() for p in root.rglob("*") if p.is_file()})

    def test_implicit_enum_members_match_actual_release_declaration_style(self):
        checks = audit.declaration_checks(DECL.replace("DOWNLOAD = 0", "DOWNLOAD").replace("BACKGROUND = 0", "BACKGROUND"))
        self.assertTrue(checks["download_action"])
        self.assertTrue(checks["background_mode"])
        checks = audit.declaration_checks(DECL.replace("DOWNLOAD = 0", "/* DOWNLOAD = 0 */ OTHER = 0"))
        self.assertFalse(checks["download_action"])

    def test_missing_files_stay_unknown(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            result = audit.audit(root)
            self.assertIsNone(result["existing_verification_receipt_matches_pin"])
            self.assertIsNone(result["sdk_metadata_matches_pin"])
            self.assertIsNone(result["default_file_transfer_agent"])
            self.assertTrue(all(v is None for v in result["declaration_checks"].values()))

    def test_bad_pin_or_metadata_do_not_inspect_declarations(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            setup(root)
            write(root, audit.PIN_RECEIPT, "synthetic unrelated content")
            result = audit.audit(root)
            self.assertFalse(result["existing_verification_receipt_matches_pin"])
            self.assertIsNone(result["default_file_transfer_agent"])
            self.assertTrue(all(v is None for v in result["declaration_checks"].values()))
            setup(root)
            write(root, audit.META, json.dumps({"apiVersion": 26,"version":"unknown","platformVersion":"26.0.0"}))
            result = audit.audit(root)
            self.assertFalse(result["sdk_metadata_matches_pin"])
            self.assertIsNone(result["default_file_transfer_agent"])

    def test_absent_capability_and_signatures_are_not_true(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            setup(root)
            write(root, audit.DEFAULT, '{"SysCaps":["synthetic.other"]}')
            changed = DECL.replace("totalTimeout?: int;", "/* totalTimeout?: int; */")
            changed = changed.replace("function remove(id: string): Promise<void>;", "/* function remove(id: string): Promise<void>; */")
            write(root, audit.DECLARATION, changed)
            result = audit.audit(root)
            self.assertFalse(result["default_file_transfer_agent"])
            self.assertFalse(result["declaration_checks"]["timeout_config"])
            self.assertFalse(result["declaration_checks"]["remove_promise"])
            self.assertTrue(result["declaration_checks"]["progress_fields"])

    def test_malformed_and_unrecognized_declarations_are_unknown(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            setup(root)
            write(root, audit.DEFAULT, "{")
            write(root, audit.DECLARATION, "declare namespace unrelated {}")
            result = audit.audit(root)
            self.assertIsNone(result["default_file_transfer_agent"])
            self.assertTrue(all(v is None for v in result["declaration_checks"].values()))

    def test_symlink_or_size_limit_never_exposes_content(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            setup(root)
            private = root / "synthetic-unrelated.txt"
            private.write_text("not SDK")
            path = root / audit.DECLARATION
            path.unlink()
            path.symlink_to(private)
            result = audit.audit(root)
            self.assertTrue(all(v is None for v in result["declaration_checks"].values()))
            path.unlink()
            path.write_bytes(b"a" * (audit.MAX_BYTES + 1))
            result = audit.audit(root)
            self.assertTrue(all(v is None for v in result["declaration_checks"].values()))
            self.assertNotIn("not SDK", json.dumps(result))

if __name__ == "__main__":
    unittest.main()
