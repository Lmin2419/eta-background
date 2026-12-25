"""Synthetic cache bytes exercise the actual existing-pin validator."""
import hashlib
from pathlib import Path
import tempfile
import unittest

from verify_utp_cache import GROUP, MODULE, verify


class UtpCacheTest(unittest.TestCase):
    def test_require_same_pinned_worker_jar_and_pom(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            version = "fixture"
            cache = root / "modules"
            files = cache / GROUP / MODULE / version / "hash-dir"
            files.mkdir(parents=True)
            artifacts = []
            for suffix in ("jar", "pom"):
                name = f"{MODULE}-{version}.{suffix}"
                data = f"synthetic {suffix}".encode()
                (files / name).write_bytes(data)
                artifacts.append(f'<artifact name="{name}"><sha256 value="{hashlib.sha256(data).hexdigest()}"/></artifact>')
            metadata = root / "metadata.xml"
            metadata.write_text(
                f'<verification-metadata><components><component group="{GROUP}" name="{MODULE}"'
                f' version="{version}">{"".join(artifacts)}</component></components></verification-metadata>')
            verify(metadata, cache)
            (files / f"{MODULE}-{version}.jar").write_bytes(b"wrong")
            with self.assertRaisesRegex(ValueError, "unverified"):
                verify(metadata, cache)
            (files / f"{MODULE}-{version}.jar").write_bytes(b"synthetic jar")
            (files / f"{MODULE}-{version}.pom").unlink()
            with self.assertRaisesRegex(ValueError, "unverified"):
                verify(metadata, cache)


if __name__ == "__main__":
    unittest.main()
