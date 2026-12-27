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

    descriptor = "add device 1: /dev/input/event5\n    KEY (0001): 0074 0075\n"

    def test_console_down_and_up(self):
        # Same pairing and SYN assertion after switching the console writer to evdev.
        with patch.object(lab, "shell", side_effect=[self.descriptor, "", self.descriptor.replace("74", "74*"),
                                                      "", self.descriptor]) as sh, \
             patch.object(lab, "input_writer"):
            lab.press(116, .8)
            self.assertEqual([c.args[4] for c in sh.call_args_list if c.args[:4] == ("su", "0", "sh", "-c")],
                             ["sendevent /dev/input/event5 1 116 1 && sendevent /dev/input/event5 0 0 0",
                              "sendevent /dev/input/event5 1 116 0 && sendevent /dev/input/event5 0 0 0"])

    def test_release_on_failure(self):
        with patch.object(lab, "power_event", side_effect=[RuntimeError(), None]) as event, \
             patch.object(lab, "input_writer"), patch.object(lab, "shell", return_value=self.descriptor):
            with self.assertRaises(RuntimeError):
                lab.press(116, .8)
            self.assertEqual(event.call_args.args, ("/dev/input/event5", False))

    def test_unconfirmed_down_does_not_count(self):
        with patch.object(lab, "power_event") as event, patch.object(lab, "input_writer"), \
             patch.object(lab, "shell", return_value=self.descriptor):
            with self.assertRaisesRegex(RuntimeError, "power-down-unconfirmed"):
                lab.press(116, .8)
            self.assertEqual(event.call_args.args, ("/dev/input/event5", False))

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

    def test_watcher_start_fails_without_copying_raw_output(self):
        import watch42
        with patch.object(watch42, "shell", return_value="private\nfailed 83") as sh, \
             patch.object(watch42, "record") as event:
            with self.assertRaisesRegex(RuntimeError, "^watch-start-failed-83$"):
                watch42.watch("start")
            sh.assert_called_once()
            event.assert_called_once_with(stage="controller-failure", operation="start", exitCode=83)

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

    def test_no_key_before_real_launcher(self):
        window = ("  Window #0 Window{1234 u0 com.example.home/.Launcher}:\n"
                  "    mHasSurface=true isOnScreen=true isVisible=true mDrawState=HAS_DRAWN\n")
        self.assertTrue(lab.drawn_launcher(window, "com.example.home"))
        self.assertFalse(lab.drawn_launcher(window, "com.example"))
        self.assertFalse(lab.drawn_launcher(window.replace("u0 ", "u0 Starting "), "com.example.home"))
        self.assertFalse(lab.drawn_launcher(window.replace("HAS_DRAWN", "DRAW_PENDING"), "com.example.home"))

    def test_keyguard_requires_lit_screen_and_interactivity(self):
        policy = ("  showing=true\n  screenState=SCREEN_STATE_ON\n"
                  "  interactiveState=INTERACTIVE_STATE_AWAKE\n")
        self.assertTrue(lab.lock_ready(policy))
        self.assertFalse(lab.lock_ready(policy, showing=False))
        self.assertTrue(lab.lock_ready(policy.replace("true", "false"), showing=False))
        self.assertFalse(lab.lock_ready(policy.replace("true", "false").replace("STATE_ON", "STATE_OFF"), showing=False))
        self.assertFalse(lab.lock_ready(policy.replace("true", "false")))
        self.assertFalse(lab.lock_ready(policy.replace("STATE_ON", "STATE_TURNING_ON")))
        self.assertFalse(lab.lock_ready(policy.replace("AWAKE", "WAKING")))

    def test_only_fixed_diagnostics_not_raw_text(self):
        with patch.object(lab, "shell", side_effect=["Active session: private", "EtaAssistantOverlay",
                                                    " showing=true\n occluded=false\n app-private"]):
            self.assertEqual(lab.diagnostic_state(), dict(assistantSession=True, overlayAllocated=True,
                                                        lockShowing=True, lockOccluded=False))

    def test_slow_state_reader_cannot_postpone_release(self):
        import threading
        released = threading.Event()
        scanning = threading.Event()
        def state(*args):
            if len(args) == 2 or scanning.is_set():
                return self.descriptor
            scanning.set()
            self.assertTrue(released.wait(2), "key-up blocked on slow evdev read")
            return self.descriptor.replace("74", "74*")
        def send(device, down):
            if not down:
                released.set()
        with patch.object(lab, "input_writer"), patch.object(lab, "shell", side_effect=state), \
             patch.object(lab, "power_event", side_effect=send), \
             patch.object(lab.time, "sleep", side_effect=lambda s: self.assertTrue(scanning.wait(1))):
            lab.press(116, .8)
        self.assertTrue(released.is_set())

    def test_wake_help_must_be_one_drawn_allowlisted_activity(self):
        help_window = ("  Window #2 Window{12ac u0 io.github.mangi.etax/"
                       "io.github.mangi.eta.agent.voice.AssistantWakeHelpActivity}:\n"
                       "  mHasSurface=true isOnScreen=true isVisible=true mDrawState=HAS_DRAWN\n")
        self.assertEqual(lab.wake_help_windows(help_window), {"12ac"})
        for original, replacement in [("u0 ", "u0 Starting "), ("u0 ", "u1 "),
                                      ("u0 ", "u0 Splash Screen "), ("isOnScreen=true", "isOnScreen=false"),
                                      ("AssistantWakeHelpActivity", "MainActivity"),
                                      ("HAS_DRAWN", "DRAW_PENDING"), ("mangi.etax", "other.etax")]:
            self.assertFalse(lab.wake_help_windows(help_window.replace(original, replacement)))
        duplicate = help_window + help_window.replace("12ac", "12ad")
        self.assertEqual(lab.wake_help_windows(duplicate), {"12ac", "12ad"})

    def test_boot_requires_user_receiver_barrier_and_launcher_without_prelaunch(self):
        with patch.object(lab, "shell", side_effect=["RUNNING_UNLOCKED", "", "", "  showing=false"]) as sh, \
             patch.object(lab, "configured", return_value=True), patch.object(lab, "awake", return_value=True), \
             patch.object(lab, "drawn_launcher", return_value=True):
            lab.boot_ready("com.example.home")
            self.assertEqual([c.args for c in sh.call_args_list],
                             [("am", "get-started-user-state", "0"), ("am", "wait-for-broadcast-barrier"),
                              ("dumpsys", "window", "windows"), ("dumpsys", "window", "policy")])

    def test_watcher_still_requires_power_menu_before_press(self):
        with patch.object(lab, "shell", side_effect=["RUNNING_UNLOCKED", "", "", "  showing=false"]), \
             patch.object(lab, "configured", return_value=True) as config, \
             patch.object(lab, "awake", return_value=True), patch.object(lab, "drawn_launcher", return_value=True), \
             patch.object(lab, "press") as send:
            lab.boot_ready("com.example.home", mode="1")
            config.assert_called_once_with("1")
            send.assert_not_called()

    def test_input_error_does_not_wait_forever_or_replay(self):
        with patch.object(lab, "input_writer", side_effect=RuntimeError("unavailable")) as sender, \
             patch.object(lab, "windows", return_value=set()), patch.object(lab, "awake", return_value=True):
            with self.assertRaisesRegex(RuntimeError, "unavailable"):
                lab.trial("boot", 1)
            sender.assert_called_once()

    def test_watcher_checks_the_guest_user_and_exports_only_flags(self):
        import watch42 as watcher
        with patch.object(watcher, "shell", side_effect=[
            " android.permission.BROADCAST_CLOSE_SYSTEM_DIALOGS: granted=true\n"
            " android.permission.ACCESS_VOICE_INTERACTION_SERVICE: granted=false",
            " PANG_SHORTCUT=ON\n PANG_RECENT=0\n private",
            "requestShow()\nerror calling showSessionForActiveService()\njava.lang.SecurityException: "
            "android.permission.ACCESS_VOICE_INTERACTION_SERVICE\n private"
        ]) as sh:
            self.assertEqual(watcher.route_state(), dict(
                consentVisible=True, staleVisible=True, closePermission=True, voicePermission=False,
                showRequested=True, permissionDenied=True, showError=True, callbackFailed=False))
            self.assertEqual(sh.call_args_list[1].args,
                             ("dumpsys", "activity", "--user", "0", "service", lab.VOICE, "pang-recent"))
            self.assertEqual(sh.call_args_list[2].args[-2:], ("-s", "VoiceInteractionManager:D"))
            self.assertTrue(all("show" not in c.args for c in sh.call_args_list))

    def test_late_cold_frame_is_separate_evidence_only(self):
        with patch.object(lab.time, "monotonic", side_effect=[11, 16]), \
             patch.object(lab, "windows", return_value={"1234"}), patch.object(lab, "record") as note, \
             patch.object(lab, "press") as send:
            self.assertIsNone(lab.note_late_boot(3, 0))
            send.assert_not_called()
            note.assert_called_once_with(stage="late-boot", n=3, lateDrawMs=16000)

    def test_cleanup_failure_still_fails_group_without_losing_next_cold_measurement(self):
        with patch.dict(os.environ, SUITE="power-boot"), patch.object(lab, "record") as note, \
             patch.object(lab, "setup"), patch.object(lab, "prepare") as prepare, \
             patch.object(lab, "clear_ui", side_effect=[None] * 9 + [RuntimeError("previous-window-still-visible")]), \
             patch.object(lab, "trial", return_value=True) as trial:
            with self.assertRaisesRegex(RuntimeError, "missing-or-duplicate-window"):
                lab.power()
            self.assertEqual(prepare.call_count, 10)
            self.assertEqual(trial.call_count, 10)
            note.assert_any_call(stage="cleanup-failed", n=10, previousVisible=True)

    def test_bound_role_and_session_delivery_are_different(self):
        role = "  mBound=true mService=private\n"
        self.assertEqual(lab.session_binding(role), dict(sessionServiceBound=None, sessionDelivered=None))
        pending = role + "  Active session:\n    mShown=true\n    mService=object@1234\n    mSession=null\n"
        self.assertEqual(lab.session_binding(pending), dict(sessionServiceBound=True, sessionDelivered=False))
        actual = pending.replace("mSession=null", "mSession=binder@abcd") + "  Other:\n    mSession=null"
        self.assertEqual(lab.session_binding(actual), dict(sessionServiceBound=True, sessionDelivered=True))
