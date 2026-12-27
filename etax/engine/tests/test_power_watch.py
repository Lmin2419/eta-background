"""10.5 – isolated gesture recognition independent of Android or the user's keyboard."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ENGINE = Path(__file__).resolve().parents[1]


class PowerWatchTest(unittest.TestCase):
    def test_gestures(self):
        with tempfile.TemporaryDirectory() as temp:
            subprocess.run([os.environ.get("JAVAC", "javac"), "-d", temp,
                            ENGINE / "src/PowerKeyGesture.java",
                            ENGINE / "src/PowerKeySources.java",
                            ENGINE / "tests/PowerKeyGestureTest.java"], check=True, timeout=30)
            subprocess.run([os.environ.get("JAVA", "java"), "-cp", temp,
                            "PowerKeyGestureTest"], check=True, timeout=10)

    def test_wake_route_after_explicit_rejection(self):
        with tempfile.TemporaryDirectory() as temp:
            subprocess.run([os.environ.get("JAVAC", "javac"), "-d", temp,
                            ENGINE / "src/PowerKeyWake.java",
                            ENGINE / "tests/PowerKeyWakeTest.java"], check=True, timeout=30)
            subprocess.run([os.environ.get("JAVA", "java"), "-cp", temp,
                            "PowerKeyWakeTest"], check=True, timeout=10)

    def test_shell_lifecycle(self):
        from shell_compat import environment, shells
        for name, shell in shells():
            with self.subTest(shell=name), tempfile.TemporaryDirectory() as temp:
                base = Path(temp)
                live = base / "eta-key-0"
                live.mkdir(mode=0o700)
                env = environment(base, shell, uid=2000)
                # Host tests run as an unprivileged Linux user. Translate only the identity
                # expected for that same UID, and substitute a real sleeping child for app_process.
                fake = base / "app_process"
                fake.write_text("""#!/bin/bash
test "$2" = --nice-name=eta-key-0 && test "$3" = PowerKeyWatch || exit 1
if test "$FAIL_START" = "yes"; then
  echo ASSISTANT > "$PWD/watch.new"
  exit 1
fi
cp "$PWD/launch" "$PWD/watch.pid"
exec -a eta-key-0 sleep 45
""")
                fake.chmod(0o700)
                uid = os.getuid()
                source = (ENGINE / "power.sh").read_text().replace(
                    "/data/local/tmp", temp).replace("/system/bin/app_process", str(fake)).replace(
                    "2000:2000", f"{uid}:{uid}").replace("2000:700", f"{uid}:700").replace(
                    "2000:400", f"{uid}:400")
                script = live / "power.sh"
                script.write_text(source)
                dex = live / "vdrive.dex"
                dex.write_bytes(b"fixture")
                dex.chmod(0o400)

                def invoke(action, ok=True):
                    proc = subprocess.run(shell + [str(script), action], cwd=live, env=env,
                                          capture_output=True, text=True, timeout=20)
                    self.assertEqual(ok, proc.returncode == 0, (action, proc.stderr))
                    return proc.stdout.strip()

                invoke("status", False)
                env["FAIL_START"] = "yes"
                denied = subprocess.run(shell + [str(script), "start"], cwd=live, env=env,
                                        capture_output=True, text=True, timeout=20)
                self.assertEqual(denied.returncode, 83)
                self.assertEqual(denied.stdout.strip(), "")
                self.assertFalse((live / "watch.new").exists())
                env.pop("FAIL_START")
                first = invoke("start")
                self.assertRegex(first, r"^running [0-9]+$")
                try:
                    self.assertEqual(first, invoke("start"))
                    self.assertEqual(first, invoke("status"))
                    pid = live / "watch.pid"
                    identity = pid.read_text()
                    pid.write_text(first.split()[1] + " 1\n")
                    invoke("status", False)
                    pid.write_text(identity)
                finally:
                    invoke("stop")
                self.assertFalse(live.exists())
