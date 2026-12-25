"""Offline tests for dependency acquisition boundaries and same-run cache transfer."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parent

class DownloadCacheTest(unittest.TestCase):
    def test_retry_only_network_and_stop_at_three(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "sleep").write_text("#!/bin/sh\nexit 0\n")
            (root / "sleep").chmod(0o700)
            probe = root / "probe"
            probe.write_text('''#!/bin/sh
echo attempt >> "$COUNT"
printf '%s\\n' "$ERROR"
exit 7
''')
            probe.chmod(0o700)
            for message, expected in (("Received status code 429", 3),
                                      ("checksum mismatch (429)", 1),
                                      ("SHA512 mismatch (429)", 1), ("compile failure", 1)):
                count = root / "count"
                count.unlink(missing_ok=True)
                proc = subprocess.run(["bash", str(TOOLS / "retry_download.sh"), str(probe)],
                    env={**os.environ, "PATH": f"{root}:{os.environ['PATH']}", "COUNT": str(count), "ERROR": message},
                    stdout=subprocess.PIPE, stderr=subprocess.PIPE)
                self.assertEqual(proc.returncode, 7)
                self.assertEqual(len(count.read_text().splitlines()), expected)

    def test_pack_contains_only_explicit_public_dependency_paths(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            home, run = root / "gradle", root / "runner"
            for path in (home / "caches/modules-2/public", run / "compile-cache/plugin-seed/public", run / "robolectric-jars"):
                path.mkdir(parents=True)
                (path / "test.jar").write_text("synthetic")
            (run / "detekt.jar").write_text("synthetic")
            (home / "secret.synthetic").write_text("not shared")
            (home / "caches/modules-2/public/cache.lock").write_text("not shared")
            env = {**os.environ, "RUNNER_TEMP": str(run), "GRADLE_USER_HOME": str(home)}
            subprocess.run(["bash", str(TOOLS / "dependency_cache.sh"), "pack"], env=env, check=True)
            import tarfile
            with tarfile.open(run / "eta-deps.tgz") as archive:
                files = [m.name for m in archive.getmembers() if m.isfile()]
            self.assertEqual(set(files), {"modules-2/public/test.jar", "plugin-seed/public/test.jar", "robolectric-jars/test.jar", "robolectric-jars/SHA256SUMS", "detekt.jar"})
            env["GRADLE_USER_HOME"] = str(root / "consumer")
            subprocess.run(["bash", str(TOOLS / "dependency_cache.sh"), "restore"], env=env, check=True)
            self.assertEqual((root / "consumer/caches/modules-2/public/test.jar").read_text(), "synthetic")

if __name__ == "__main__":
    unittest.main()
