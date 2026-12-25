#!/usr/bin/env python3
import json
import unittest
from replay_task import replay, LIMIT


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

    def test_rejects_excess(self):
        for value in (b"[" * 10000, b" " * (LIMIT + 1), b'{"a":true,"a":true}'):
            with self.assertRaises(ValueError):
                replay(value)


if __name__ == "__main__":
    unittest.main()
