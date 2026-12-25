#!/usr/bin/env python3
import json
import unittest
from types import SimpleNamespace
from unittest.mock import patch
from replay_task import decide, replay, LIMIT


class ReviewTest(unittest.TestCase):
    def test_stops(self):
        for code in ("LIST_END", "PERMISSION_REQUIRED", "STILL_LOADING", "KEYBOARD_BLOCKING",
                     "SENSITIVE", "GAVE_UP", "LIMIT", "UNREADABLE", "MODEL_FAILED", "CONFUSED",
                     "NO_CHANGE", "LOOPING"):
            with self.subTest(code=code):
                steps = [{"decision": "tap", "nodes": [], "ms": 10, "result": s} for s in ("RETURNED", code)]
                case = dict(format=1, steps=steps, stop=code)
                self.assertEqual((2, code), replay(json.dumps(case).encode()))
                case["stop"] = "DONE"
                with self.assertRaises(ValueError):
                    replay(json.dumps(case).encode())

    def test_failed_recovery_stops_only_on_last_frame(self):
        steps = [
            dict(decision="tap", result="SKIPPED", nodes=[], ms=1, calls=["tap_element"]),
            dict(decision="open", result="ACTION_FAILED", nodes=[], ms=2, calls=["launch_app"]),
        ]
        task = dict(format=1, steps=steps, stop="ACTION_FAILED")
        self.assertEqual((2, "ACTION_FAILED"), replay(json.dumps(task).encode()))
        steps[0]["result"] = "ACTION_FAILED"
        with self.assertRaises(ValueError):
            replay(json.dumps(task).encode())

    def test_frames_and_points_are_bounded(self):
        step = dict(decision="tap", result="NO_CHANGE", nodes=[], ms=1, x=0, y=999)
        frames = {"0": {"width": 400, "height": 750, "labels": []}}
        task = dict(format=1, steps=[step], stop="NO_CHANGE", detail={"frames": frames})
        self.assertEqual((1, "NO_CHANGE"), replay(json.dumps(task).encode()))
        for frame in ({"jpeg": "!"}, {"jpeg": "0" * 32001}, {"jpeg": "/9j/2Q==", "width": 18000, "height": 1}):
            frames["0"] = frame
            with self.assertRaises(ValueError):
                replay(json.dumps(task).encode())
        frames.clear()
        for n in (True, 1000, -1, "1"):
            step["x"] = n
            with self.assertRaises(ValueError):
                replay(json.dumps(task).encode())

    def test_decide_reexecutes_only_the_sample_even_on_repeat(self):
        with patch("replay_task.subprocess.run") as runner, patch("pathlib.Path.unlink", autospec=True):
            runner.return_value = SimpleNamespace(returncode=1)
            sample = dict(format=1, steps=[dict(decision="tap", result="NO_CHANGE", nodes=[], ms=2)], stop="NO_CHANGE")
            with self.assertRaises(SystemExit):
                decide(json.dumps(sample).encode())
            args = runner.call_args.args[0]
            self.assertIn("--tests", args)
            self.assertIn("--rerun", args)
            self.assertNotIn("--rerun-tasks", args)

    def test_rejects_excess(self):
        for value in (b"[" * 10000, b" " * (LIMIT + 1), b'{"a":true,"a":true}'):
            with self.assertRaises(ValueError):
                replay(value)


if __name__ == "__main__":
    unittest.main()
