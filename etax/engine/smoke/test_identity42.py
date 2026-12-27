import subprocess
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, call

sys.path.insert(0, str(Path(__file__).resolve().parent))
from run import Smoke


class IdentityTest(unittest.TestCase):
    def device(self, sdk, reconnected, uid, final="0"):
        fixture = Mock()
        fixture.shell.side_effect = [sdk, "1", "userdebug", reconnected, uid, final]
        fixture.adb.side_effect = [None, subprocess.CalledProcessError(1, "adb"), None,
                                   b"eta_smoke\nOK", None, None]
        return fixture

    def test_adbd_disconnect_never_downgrades_root_suite(self):
        for sdk in ("36", "37"):
            for current, requests in [("0", 1), ("2000", 2)]:
                fixture = self.device(sdk, sdk, current)
                Smoke.set_identity(fixture, True)
                self.assertEqual(fixture.adb.call_args_list.count(call("root")), requests)
                self.assertEqual(fixture.shell.call_args_list[-1], call("id", "-u"))

    def test_different_image_or_identity_cannot_continue(self):
        for new_sdk, user in [("37", "2000"), ("36", "1000")]:
            fixture = self.device("36", new_sdk, user)
            with self.assertRaises(RuntimeError):
                Smoke.set_identity(fixture, True)
            self.assertEqual(fixture.adb.call_args_list.count(call("root")), 1)

    def test_unprivileged_final_identity_still_fails(self):
        fixture = self.device("37", "37", "2000", "2000")
        with self.assertRaisesRegex(RuntimeError, "unexpected adb identity"):
            Smoke.set_identity(fixture, True)
