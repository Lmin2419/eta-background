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
