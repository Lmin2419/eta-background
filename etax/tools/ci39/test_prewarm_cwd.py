"""Regression for recovery's historical checkout lacking verification metadata."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parent

class PrewarmCwdTest(unittest.TestCase):
    def test_plugin_seed_current_metadata_gradle_caller_project(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            current = root / "current"
            old = current / "old"
            tools = current / "etax/tools/ci39"
            seed = current / "etax/tools/ci36"
            runner = root / "runner"
            for path in (tools, seed, old, current / "gradle", runner):
                path.mkdir(parents=True)
            for name in ("prewarm.sh", "retry_download.sh", "prewarm.gradle"):
                shutil.copyfile(TOOLS / name, tools / name)
            (current / "gradle/verification-metadata.xml").write_text("<synthetic/>")
            (seed / "plugin_seed.py").write_text(
                "from pathlib import Path\nimport os,sys\n"
                "assert Path.cwd() == Path(os.environ['GITHUB_WORKSPACE'])\n"
                "assert Path('gradle/verification-metadata.xml').is_file()\n"
                "Path(sys.argv[1]).mkdir(parents=True)\n"
                "Path(sys.argv[1], 'checked').write_text('pinned fixture')\n"
            )
            fake = old / "gradlew"
            fake.write_text('''#!/usr/bin/env bash
set -euo pipefail
test "$PWD" = "$GITHUB_WORKSPACE/old"
test ! -e gradle/verification-metadata.xml
test -f "$RUNNER_TEMP/compile-cache/plugin-seed/checked"
test "${@: -1}" = eta39ResolveDependencies
printf '%s\\n' "$@" > "$RUNNER_TEMP/gradle-args"
''')
            fake.chmod(0o700)
            env = {**os.environ, "GITHUB_WORKSPACE": str(current), "RUNNER_TEMP": str(runner)}
            subprocess.run(["bash", str(tools / "prewarm.sh")], cwd=old, env=env, check=True)
            self.assertIn("eta39ResolveDependencies", (runner / "gradle-args").read_text())
            self.assertFalse((old / "gradle/verification-metadata.xml").exists())

if __name__ == "__main__":
    unittest.main()
