"""Synthetic branch/route gate fixture; no device, Gradle, or network."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SELECT = Path(__file__).resolve().parents[2] / "engine/smoke/select_suites.py"
BASE = ["launch", "root", "shell", "overlay", "pages", "recovery", "stress", "profile"]


class EnduranceSelectionTest(unittest.TestCase):
    def test_final_only_and_require_actual_route_and_analyzer(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            driver = root / "app/src/androidTest/kotlin/io/github/mangi/eta/SmokeDriver.kt"
            analyzer = root / "etax/tools/ci39/endurance/analyze.py"
            driver.parent.mkdir(parents=True)
            analyzer.parent.mkdir(parents=True)
            leak = root / "etax/tools/ci39/leak/analyze.py"
            leak.parent.mkdir(parents=True)
            leak.touch()
            driver.write_text('"leak39" -> stressMemory39()\n"endurance39" -> endurance39()')
            def selected(ref):
                out = subprocess.check_output(["python3", str(SELECT), "--all"], cwd=root,
                    env={**os.environ, "GITHUB_REF_NAME": ref}, text=True)
                return json.loads(out.removeprefix("suites="))
            self.assertEqual(selected("codex39/all"), BASE + ["leak39"])
            analyzer.touch()
            self.assertEqual(selected("codex39/0"), BASE + ["leak39"])
            self.assertEqual(selected("codex39/12"), BASE + ["leak39"])
            self.assertEqual(selected("codex39/all"), BASE + ["leak39", "endurance39-small", "endurance39-large"])
            driver.write_text('"leak39" -> stressMemory39()')
            self.assertEqual(selected("codex39/all"), BASE + ["leak39"])

if __name__ == "__main__":
    unittest.main()
