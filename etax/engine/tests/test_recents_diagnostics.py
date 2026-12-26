"""Offline checks of smoke's diagnostic evidence, never of a device's user intent.

All events are fabricated text. A matching diagnostic is not permission to move
an activity, and none of these tests calls ADB, starts an activity, or changes the
engine. The actual 06 acceptance assertions remain in smoke/run.py.
"""
import importlib.util
from pathlib import Path
import sys
import tempfile
import types
import unittest
from unittest.mock import patch


# Smoke's rendering helpers use Pillow, but the host engine tests also run on
# machines without it. Load the real smoke module and stub just that optional
# import when absent; no rendering is done here.
path = Path(__file__).resolve().parents[1] / "smoke" / "run.py"
spec = importlib.util.spec_from_file_location("eta_smoke_diagnostics", path)
smoke = importlib.util.module_from_spec(spec)
if importlib.util.find_spec("PIL") is None:
    pillow = types.ModuleType("PIL")
    pillow.Image = None
    with patch.dict(sys.modules, {"PIL": pillow}):
        spec.loader.exec_module(smoke)
else:
    spec.loader.exec_module(smoke)


class DiagnosticFixture(smoke.Smoke):
    """Only the two existing read-only diagnostic command paths are allowed."""
    def __init__(self, log="", events="", home_task=None, out=None):
        self.log = log
        self.events = events
        self.home_task = home_task
        self.out = out
        self.verified_avd = True  # gates only the file-writing diagnostic in this stub

    def shell(self, *args):
        if args == ("cat", smoke.LOG) or args == ("sh", "-c", "test ! -f " + smoke.LOG + " || cat " + smoke.LOG):
            return self.log
        if args == ("logcat", "-b", "events", "-v", "epoch", "-d", "-t", "500"):
            return self.events
        raise AssertionError("unexpected command in offline diagnostic")

    def adb(self, *args, **kwargs):
        raise AssertionError("no device access in offline diagnostic")

    def rpc(self, *args, **kwargs):
        raise AssertionError("no engine action in offline diagnostic")


class RecentsDiagnosticsTest(unittest.TestCase):
    def test_window_flags_are_not_dispatcher_rejections(self):
        from unittest.mock import Mock
        sample = Mock()
        sample.shell.side_effect = ["", "touchOcclusionMode=BLOCK_UNTRUSTED\n" * 13 +
                                   "Inconsistent event: MotionEvent, reason: Invalid DOWN event - pointers already down"]
        smoke.Smoke.input_diagnosis(sample, 2)
        sample.record.assert_any_call("dispatcher_recent TOUCH_OCCLUDED count=0")
        sample.record.assert_any_call("dispatcher_recent POINTER_STILL_DOWN count=1")
        sample.record.assert_any_call("dispatcher_recent INCONSISTENT count=1")
        sample.shell.side_effect = ["", "Dropping untrusted touch event due to test"]
        smoke.Smoke.input_diagnosis(sample, 2)
        sample.record.assert_any_call("dispatcher_recent TOUCH_OCCLUDED count=1")

    def test_ambiguous_or_incomplete_evidence_does_not_increment_takeover(self):
        fixture = DiagnosticFixture()
        baseline = fixture.recents_counts(8, 4)
        self.assertEqual((0, 0, 0, 0), baseline)
        fixture.log = "\n".join([
            "event=recents_raise_ignored task=8 reason=main_screen_in_app",
            "event=recents_raise_signal task=8",
            "event=recents_restart_signal task=8 display=4 visible=true",
            "event=recents_restart_signal task=8 display=41 visible=true",
            "event=recents_takeover task=81 from=4",
            "event=recents_takeover task=8 from=41",
        ])
        self.assertEqual((0, 1, 1, 1), fixture.recents_counts(8, 4))
        self.assertEqual(baseline[0], fixture.recents_counts(8, 4)[0])

    def test_previous_actual_takeover_record_is_not_new_evidence(self):
        fixture = DiagnosticFixture("event=recents_takeover task=8 from=4\n")
        before = fixture.recents_counts(8, 4)
        fixture.log += "event=recents_restart_signal task=8 display=4\n"
        after = fixture.recents_counts(8, 4)
        self.assertEqual(1, before[0])
        self.assertEqual(before[0], after[0])
        self.assertEqual(before[3] + 1, after[3])

    def test_task_matching_uses_task_field_not_display_user_or_root(self):
        # Synthetic numeric collisions: none are UI actions or real device logs.
        fixture = DiagnosticFixture(events="\n".join([
            "1.000 1 2 I wm_task_moved: [8,8,4,1,0]",
            "1.010 1 2 I wm_task_moved: [9,8,4,1,0]",
            "1.020 1 2 I wm_task_moved: [9,9,8,1,0]",
            "1.030 1 2 I wm_task_to_front: [8,9,4]",
            "1.040 1 2 I wm_task_to_front: [0,8,4]",
            "1.050 1 2 I wm_task_moved: [81,81,4,1,0]",
        ]))
        signals = fixture.task_signals(8)
        self.assertEqual(2, len(signals))
        self.assertEqual({"1.000", "1.040"}, {line.split()[0] for line in signals})
        self.assertEqual(signals, fixture.task_signals(8))  # old lines alone add no delta

    def test_unknown_or_stale_pair_is_not_new_diagnostic_evidence(self):
        fixture = DiagnosticFixture()
        # Even a candidate pair is diagnostic-only: never counted as a takeover.
        a = "1.000 1 2 I wm_task_moved: [2,2,0,1,0]"
        b = "1.040 1 2 I wm_task_moved: [8,8,4,1,0]"
        self.assertEqual("unknown", fixture.count_home_pairs(8, 4, {b}, [a, b]))
        fixture.home_task = 2
        self.assertEqual(0, fixture.count_home_pairs(8, 4, set(), [a, b]))
        self.assertEqual(1, fixture.count_home_pairs(8, 4, {b}, [a, b]))
        self.assertEqual(0, fixture.recents_counts(8, 4)[0])

    def test_redacted_diagnostic_keeps_numeric_fields_not_private_text(self):
        with tempfile.TemporaryDirectory() as temp:
            fixture = DiagnosticFixture(out=Path(temp), log="\n".join([
                "event=recents_restart_signal task=8 display=4 primaryType=2 visible=true fixture-private-text",
                "event=recents_raise_ignored task=8 reason=main_screen_in_app fixture-private-text",
                "unrelated fixture-private-text",
            ]))
            fixture.record_events()
            report = (Path(temp) / "vdrive.log").read_text(encoding="utf8")
            self.assertIn("event=recents_restart_signal task=8 display=4 primaryType=2 visible=true", report)
            self.assertIn("event=recents_raise_ignored task=8 reason=main_screen_in_app", report)
            self.assertNotIn("fixture-private-text", report)
            self.assertNotIn("recents_takeover", report)


class EmulatorIdentity42Test(unittest.TestCase):
    def client(self, users, avd=b"eta_smoke"):
        from unittest.mock import Mock
        import subprocess
        client = Mock()
        users = iter(users)
        def shell(*args):
            if args == ("id", "-u"):
                return next(users)
            return {"ro.build.version.sdk": "37", "ro.kernel.qemu": "1", "ro.build.type": "userdebug"}[args[-1]]
        client.shell.side_effect = shell
        attempts = iter([True, False])
        def adb(*args, **kwargs):
            if args == ("root",) and next(attempts):
                raise subprocess.CalledProcessError(1, "adb root")
            if args == ("emu", "avd", "name"):
                return avd
        client.adb.side_effect = adb
        return client

    def test_transport_reset_requires_real_root_uid(self):
        from unittest.mock import call
        for ids, count in [(["0", "0"], 1), (["2000", "0"], 2)]:
            client = self.client(ids)
            smoke.Smoke.set_identity(client, True)
            self.assertEqual(count, client.adb.call_args_list.count(call("root")))
        with self.assertRaises(RuntimeError):
            smoke.Smoke.set_identity(self.client(["2000", "2000"]), True)
        with self.assertRaises(RuntimeError):
            smoke.Smoke.set_identity(self.client([], b"not-the-test-device"), True)
