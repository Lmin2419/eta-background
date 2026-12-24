"""Run independent reproductions. Each failed trial is preserved and makes the campaign fail."""
import collections
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET


def campaign(label):
    assert os.environ.get("GITHUB_ACTIONS") == "true"
    out = Path("build/flake-results") / label
    out.mkdir(parents=True, exist_ok=False)
    counts = collections.Counter()
    for index in range(1, 21):
        results = Path("app/build/test-results/testDebugUnitTest")
        if results.exists():
            shutil.rmtree(results)
        command = ["./gradlew", "--no-configuration-cache", "--max-workers=2", ":app:testDebugUnitTest",
                   "--rerun", "--tests", "*.CharacterImportPreviewTest"]
        proc = subprocess.run(command, check=False)
        files = sorted(results.glob("TEST-*.xml"))
        if not files or proc.returncode:
            counts["failed runs"] += 1
        for xml in files:
            shutil.copy(xml, out / f"{index}-{xml.name}")
            for case in ET.parse(xml).findall("testcase"):
                if case.find("failure") is not None or case.find("error") is not None:
                    counts[case.attrib["name"]] += 1
        (out / "status.txt").write_text(f"{index}/20 trials\\n{dict(counts)}")
    return int(bool(counts))


if __name__ == "__main__":
    sys.exit(campaign(sys.argv[1]))
