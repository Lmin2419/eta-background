import asyncio
import os
import threading
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from scroll_cost import SCENES, LinuxMeter, Sample, frame_row, paired_row, gesture, positions, report


class ScrollCostTest(unittest.TestCase):
    def test_real_roots_and_trajectory(self):
        views = ['AgentHomeScreen', 'ConversationPanePanel', 'ArtifactLibraryScreen', 'AppearanceSettingsScreen']
        self.assertEqual(list(SCENES), ['rich-history', 'conversations', 'library', 'settings'])
        for name, view in zip(SCENES, views):
            page, _ = SCENES[name]
            src = Path(__file__).resolve().parent / 'pages' / (page+'.ets')
            self.assertIn(view+'({', src.read_text())
            points = gesture(name)
            self.assertEqual(len(points), 25)
            self.assertTrue(all(p['x'] == 184 for p in points))
            down = name == 'rich-history'
            self.assertEqual(points[0]['y'], 286 if down else 645)
            for a, b in zip(points, points[1:]):
                self.assertIn(b['y']-a['y'], [16, 17] if down else [-16, -17])

    def test_cpu_split_is_separate_from_wall_and_top_is_per_frame(self):
        start = Sample(100, 20, {'preview-1': 200, 'main': 2, 'mesa-2': 1, 'gc-3': 9, 'ace-4': 5, 'gone': 99})
        end = Sample(200, 50, {'preview-1': 201, 'main': 13, 'mesa-2': 8, 'gc-3': 18, 'ace-4': 7, 'new': 180})
        self.assertEqual(frame_row(1, start, (160, 25), end),
                         (1, 5, 25, 30, 60, 40, 'main=11 gc-3=9 mesa-2=7'))
        later = Sample(280, 51, {**end.threads, 'ace-4': 8})
        self.assertEqual(frame_row(2, end, (211, 51), later)[-1], 'ace-4=1')

    def test_two_pipes_require_both_events_and_allow_either_order(self):
        start = Sample(10, 1, {'main': 1})
        first = Sample(20, 4, {'main': 4})
        last = Sample(25, 6, {'main': 6})
        expected = (0, 3, 2, 5, 10, 5, 'main=5')
        self.assertEqual(paired_row(0, start, first, last), expected+('ack',))
        self.assertEqual(paired_row(0, start, last, first), expected+('image',))
        for ack, image in [(None, first), (first, None)]:
            with self.assertRaises(RuntimeError):
                paired_row(0, start, ack, image)

    def test_invalid_clocks_and_missing_work_abort(self):
        start = Sample(10, 10, {'main': 1})
        for end in [Sample(20, 11, {'main': 1}), Sample(20, 11, {'main': 0}),
                    Sample(8, 11, {'main': 2}), Sample(20, 9, {'main': 2})]:
            with self.assertRaises(RuntimeError):
                frame_row(0, start, (12, 10), end)

    def test_report_needs_scroll_and_all_frames(self):
        node = {'type': 'Text', 'text': 'Private body', 'rect': [1, 5, 10, 10]}
        before = positions([node])
        after = positions([{**node, 'rect': [1, 50, 10, 10]}])
        self.assertEqual(before, positions([{**node, 'text': 'Different'}]))
        rows = [(i, 3, 2, 5, 7, 8, 'main=5', 'ack') for i in range(24)]
        for bad, end in [(rows, before), (rows, ()), (rows[1:], after), (rows[::-1], after)]:
            with self.assertRaises(RuntimeError):
                report(bad, before, end)
        output = report(rows, before, after)
        self.assertNotIn('Private', output)
        self.assertEqual(len(output.splitlines()), 25)

    def test_scheduler_filter_never_reports_arbitrary_thread_names(self):
        with tempfile.TemporaryDirectory() as temp:
            meter = LinuxMeter(os.getpid())
            meter.tasks = Path(temp)
            for task, source in [(meter.pid, 'Previewer'), (meter.pid+1, 'Private message')]:
                folder = meter.tasks / str(task)
                folder.mkdir()
                (folder / 'comm').write_text(source)
                (folder / 'schedstat').write_text('12000 0 1')
            self.assertEqual(meter.snapshot().threads, {'main': 12000, 'thread-1': 12000})

    def test_live_child_clock(self):
        # Verifies access to Linux child process counters. No benchmark data.
        child = subprocess.Popen([sys.executable, '-c', 'import time; print(1, flush=True); time.sleep(5)'],
                                 stdout=subprocess.PIPE)
        try:
            self.assertEqual(child.stdout.readline(), b'1\n')
            meter = LinuxMeter(child.pid)
            self.assertGreater(meter.snapshot().cpu, 0)
            self.assertIn('main', meter.snapshot().threads)
        finally:
            child.terminate()
            child.wait()
            child.stdout.close()


class ImagePipeTest(unittest.IsolatedAsyncioTestCase):
    async def test_image_already_received_before_pointer_reply_is_preserved(self):
        from run import Probe

        async def image_pipe():
            yield b'not an image'
            yield b'\xff\xd8\xff'
            yield b'\xff\xd8\xff'

        # Exercise the real callbacks without emitting any profiling data.
        class Meter:
            def __init__(self):
                self.samples = iter([Sample(20, 4, {'main': 4}), Sample(25, 6, {'main': 6})])
            def snapshot(self):
                return next(self.samples)

        probe = Probe.__new__(Probe)
        probe.ws = image_pipe()
        probe.frames = 0
        probe.meter = Meter()
        probe.pointer_event = threading.Event()
        probe.pointer_pending = 'MouseMove'
        probe.drawn = asyncio.get_running_loop().create_future()
        await probe.frames_loop()
        self.assertEqual(probe.frames, 2)
        self.assertTrue(probe.drawn.done())
        self.assertFalse(probe.pointer_event.is_set())
        probe.pointer_reply('MouseMove', True)
        self.assertTrue(probe.pointer_accepted)
        row = paired_row(0, Sample(10, 1, {'main': 1}), probe.receipt, probe.drawn.result())
        self.assertEqual(row, (0, 3, 2, 5, 10, 5, 'main=5', 'image'))


if __name__ == '__main__':
    unittest.main()
