"""Negative checks for the offline cross-check of preview logs."""
import json
from pathlib import Path
import runpy
import tempfile
import unittest

verify = runpy.run_path(str(Path(__file__).with_name('verify-cloud-steps.py')))['verify']


class Evidence(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        script = self.root / 'scripts/ui-preview/shard-plan.py'
        script.parent.mkdir(parents=True)
        script.write_text("""SHARDS = 1
def scenarios(project):
    return [{'name':'home', 'page':'pages/FoundationPreview', 'sha256':'fixture', 'path':'home.json'}]
""")
        (self.root / 'home.json').write_text(json.dumps({'steps': [
            {'tap': {'enabled': True}}, {'restart': True, 'only': 'device'}, {'back': True}]}))
        self.lines = ['2026-01-01T10:00:00.000Z == home', 'PASS 01 {"tap": {"enabled": true}}', 'PASS 03 {"back": true}']

    def check(self, lines):
        (self.root / '123.log').write_text('\n'.join(lines))
        return verify(self.root, self.root)

    def test_distinguish_device_only(self):
        self.assertEqual(self.check(self.lines)[0][-3:], (2, 1, 1))

    def test_missing_and_extra_steps(self):
        for lines in ([], self.lines[:-1], self.lines + [self.lines[-1]], self.lines + self.lines,
                      [*self.lines[:2], 'PASS 02 {"restart": true, "only":"device"}', self.lines[-1]]):
            with self.assertRaises(ValueError):
                self.check(lines)

    def test_different_selector_type_or_order(self):
        for lines in ([self.lines[0], self.lines[1].replace('true','1'), self.lines[2]],
                      [self.lines[0], self.lines[2], self.lines[1]]):
            with self.assertRaises(ValueError):
                self.check(lines)


if __name__ == '__main__':
    unittest.main()
