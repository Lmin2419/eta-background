import os
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
import power42 as lab


class PowerTest(unittest.TestCase):
    def test_requires_hosted_guest(self):
        with patch.dict(os.environ, {}, clear=True), patch.object(lab, "adb") as adb:
            with self.assertRaises(RuntimeError):
                lab.guard("37")
            adb.assert_not_called()

    def test_console_down_and_up(self):
        with patch.object(lab, "adb", return_value=b"OK\r\n") as adb, patch.object(lab.time, "sleep"):
            lab.press(116, .8)
            self.assertEqual([call.args for call in adb.call_args_list],
                             [("emu", "event", "send", "1:116:1", "0:0:0"),
                              ("emu", "event", "send", "1:116:0", "0:0:0")])

    def test_release_on_failure(self):
        with patch.object(lab, "event", side_effect=[RuntimeError(), None]) as event:
            with self.assertRaises(RuntimeError):
                lab.press(116, .8)
            self.assertEqual(event.call_args.args, (116, False))

    def test_only_drawn_pang_window_counts(self):
        block = """  Window #3 Window{1abc u0 EtaAssistantOverlay}:
  mHasSurface=true isOnScreen=true isVisible=true mDrawState=HAS_DRAWN
"""
        other = block.replace("EtaAssistantOverlay", "VoiceInteractionSession")
        self.assertEqual(lab.shown(other + block), {"1abc"})
        self.assertEqual(lab.shown(block + block.replace("1abc", "2abc")), {"1abc", "2abc"})
        for bad in ("isVisible=true", "isOnScreen=true", "mHasSurface=true", "mDrawState=HAS_DRAWN"):
            self.assertFalse(lab.shown(block.replace(bad, bad.split("=")[0] + "=false") + other))

    def test_fallback_only_for_denied_overlay(self):
        block = """  Window #3 Window{1abc u0 io.github.mangi.etax/.AssistantExplanationActivity}:
  mHasSurface=true isOnScreen=true isVisible=true mDrawState=HAS_DRAWN
"""
        self.assertFalse(lab.shown(block))
        self.assertTrue(lab.shown(block, fallback=True))
        self.assertFalse(lab.shown(block.replace("AssistantExplanation", "Main"), fallback=True))

    def test_watcher_birth_and_cpu_ticks(self):
        from watch42 import times
        fields = list(range(3, 40))
        self.assertEqual(times("9742 (name (nested)) " + " ".join(map(str, fields))), (22, 29))

    def test_watch_opt_in_readback_ignores_unrelated_text(self):
        import watch42
        with patch.object(watch42, "shell", return_value="  PANG_RECENT=0\n  PANG_SHORTCUT=OFF\n"):
            self.assertEqual(watch42.shortcut_state()[1], "OFF")
        with patch.object(watch42, "shell", return_value="unexpected-PANG_SHORTCUT=ON"):
            self.assertIsNone(watch42.shortcut_state())

    def test_assistant_must_have_live_service(self):
        values = ["5", lab.VOICE, lab.VOICE]
        for text, expected in [("true mService=Binder", True), ("true mService=null", False),
                               ("false mService=Binder", False)]:
            with patch.object(lab, "setting", side_effect=values), patch.object(lab, "shell",
                return_value="mComponent=" + lab.VOICE + "\n  mBound=" + text):
                self.assertEqual(bool(lab.configured("5")), expected)
