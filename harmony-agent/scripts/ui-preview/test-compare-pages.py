"""Test the archive pairing rules with a small synthetic capture folder."""
from pathlib import Path
import runpy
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

    def test_unrelated_screens_are_left_unpaired(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root/'page-Settings.png').touch()
            self.assertEqual(reference(root,'CalendarConfirm','cover'), (None,False))
            states = module['STATE_REFERENCES']
            self.assertTrue(set(states).isdisjoint(states.values()))


if __name__ == '__main__':
    unittest.main()
