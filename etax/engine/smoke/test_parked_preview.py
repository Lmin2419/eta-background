"""A parked task can be stopped while retaining its display and identity."""
import base64
import io
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, call

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from run import COLORS, PKG, Smoke


class ParkedPreviewTest(unittest.TestCase):
    def setUp(self):
        self.smoke = object.__new__(Smoke)
        self.smoke.session = "eta-smoke:first"
        self.smoke.record = Mock()
        self.session = dict(displayId=2, sessionId=self.smoke.session, package=PKG, parked=True,
                            capturing=False, takenOver=False, handingOver=False, closing=False)
        status = dict(sessions=[self.session])
        payload = io.BytesIO()
        Image.new("RGB", (160, 240), COLORS["initial"]).save(payload, "JPEG")
        self.frame = dict(ok=True, taskId=8, geometry=dict(displayId=2),
                          image=base64.b64encode(payload.getvalue()).decode())
        self.smoke.rpc = Mock(side_effect=[status, self.frame, dict(ok=True), status])
        paused = "Display #2\n  Hist #0: ActivityRecord{abc u0 " + PKG + "/.SmokeActivity t8}"
        active = paused + "\n  mResumedActivity: ActivityRecord{abc u0 " + PKG + "/.SmokeActivity t8}"
        self.smoke.shell = Mock(side_effect=[paused, paused, active, active, paused])

    def test_paused_is_verified_after_read_only_wake_and_capture_is_released(self):
        self.smoke.check_parked_preview(2, 8)
        preview = dict(runId="eta-smoke", package=PKG, owner="eta-smoke-read-only")
        self.assertEqual(self.smoke.rpc.call_args_list, [
            call("status"),
            call("preview_frame", edge=640, accept=("NO_FRAME", "FRAME_GEOMETRY_CHANGED"), **preview),
            call("preview_release", **preview),
            call("status"),
        ])
        self.assertEqual(5, self.smoke.shell.call_count)

    def test_wrong_display_fails_before_reading(self):
        self.session["displayId"] = 0
        with self.assertRaisesRegex(RuntimeError, "parked session"):
            self.smoke.check_parked_preview(2, 8)
        self.smoke.rpc.assert_called_once_with("status")

    def test_recreated_task_is_not_the_parked_task(self):
        self.frame["taskId"] = 9
        with self.assertRaisesRegex(RuntimeError, "another task"):
            self.smoke.check_parked_preview(2, 8)
        self.assertEqual("preview_release", self.smoke.rpc.call_args.args[0])
