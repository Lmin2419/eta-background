"""Regression for restool's empty per-line resource-array rejection."""
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / 'scripts'))
spec = importlib.util.spec_from_file_location('pang_generator', ROOT / 'scripts/port-eta-pang.py')
pang = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pang)

class PangLineResourcesTest(unittest.TestCase):
    def test_no_fresh_keys_leave_no_file_and_check_rejects_stale(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'pang_line_shell.json'
            empty = {'string': [], 'plural': []}
            pang.emit_line_resources(path, empty, False)
            self.assertFalse(path.exists())
            pang.emit_line_resources(path, empty, True)
            for stale in ('{"string":[]}', '{"string":[{"name":"old","value":"old"}]}'):
                path.write_text(stale)
                with self.assertRaisesRegex(ValueError, 'Unexpected generated output'):
                    pang.emit_line_resources(path, empty, True)
                self.assertEqual(stale, path.read_text())
                pang.emit_line_resources(path, empty, False)
                self.assertFalse(path.exists())

    def test_only_nonempty_arrays_are_emitted_and_checked(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'pang_line_shell.json'
            strings = [{'name': 'title', 'value': 'Title'}]
            plurals = [{'name': 'count', 'value': [{'quantity': 'other', 'value': '%d'}]}]
            for table, expected in (
                ({'string': strings, 'plural': []}, {'string': strings}),
                ({'string': [], 'plural': plurals}, {'plural': plurals}),
                ({'string': strings, 'plural': plurals}, {'string': strings, 'plural': plurals}),
            ):
                pang.emit_line_resources(path, table, False)
                self.assertEqual(expected, json.loads(path.read_text()))
                pang.emit_line_resources(path, table, True)
            path.write_text('{"string":[]}')
            with self.assertRaises(ValueError):
                pang.emit_line_resources(path, {'string': strings, 'plural': []}, True)
            self.assertEqual('{"string":[]}', path.read_text())

if __name__ == '__main__':
    unittest.main()
