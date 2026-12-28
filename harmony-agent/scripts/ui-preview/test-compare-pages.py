"""Test the archive pairing rules with a small synthetic capture folder."""
from pathlib import Path
import csv
import json
import runpy
from PIL import Image
import tempfile
import unittest

module = runpy.run_path(str(Path(__file__).with_name('compare-pages.py')))
reference = module['reference']


class Matches(unittest.TestCase):
    def test_different_state_never_counts_as_exact(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            base = root/'k10-ScheduledTaskDetail-dark.png'
            base.touch()
            self.assertEqual(reference(root,'ScheduledTaskReopened','dark'), (base,False))
            self.assertEqual(reference(root,'ScheduledTaskDetail','dark'), (base,True))
            state = root/'page-ScheduledTaskReopened.png'
            state.touch()
            self.assertEqual(reference(root,'ScheduledTaskReopened','dark'), (state,False))
            direct = root/'ScheduledTaskReopened-dark.png'
            direct.touch()
            self.assertEqual(reference(root,'ScheduledTaskReopened','dark'), (direct,True))

    def test_component_is_traceable_and_does_not_override_a_matching_page(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            root = base/'components'
            manifest = Path(__file__).with_name('component-references.json')
            for group in json.loads(manifest.read_text())['groups']:
                self.assertTrue(group['pages'])
                for path in group['images'].values():
                    self.assertFalse(Path(path).is_absolute())
                    self.assertNotIn('..', Path(path).parts)
                    dest = root/path
                    dest.parent.mkdir(exist_ok=True, parents=True)
                    Image.new('RGB', (50, 50)).save(dest)
            refs = module['component_references'](root)
            component = root/'eta-stage3/pages5/voice-dark-after.png'
            self.assertEqual(reference(base, 'SpeechSettings', 'dark', refs), (component, False))
            captures = base/'captures'
            (captures/'dark').mkdir(parents=True)
            Image.new('RGB', (40, 80)).save(captures/'dark/SpeechSettings.jpg')
            result = base/'pairs'
            module['compare'](base, captures, result, root)
            with (result/'index.csv').open(encoding='utf-8-sig') as stream:
                row = next(row for row in csv.DictReader(stream) if row['mode'] == 'dark')
            self.assertEqual(row['match'], 'reference-only')
            self.assertEqual(row['android'], component.relative_to(root).as_posix())
            self.assertTrue((result/row['pair']).is_file())
            direct = base/'SpeechSettings-dark.png'
            direct.touch()
            self.assertEqual(reference(base, 'SpeechSettings', 'dark', refs), (direct, True))
            component.unlink()
            with self.assertRaises(ValueError):
                module['component_references'](root)

    def test_unrelated_screens_are_left_unpaired(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root/'page-Settings.png').touch()
            self.assertEqual(reference(root,'CalendarConfirm','cover'), (None,False))
            states = module['STATE_REFERENCES']
            self.assertTrue(set(states).isdisjoint(states.values()))


if __name__ == '__main__':
    unittest.main()
