"""Run independent reproductions. Each failed trial is preserved and makes the campaign fail."""
import collections
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET


def read_trial(files, returncode):
    problems = collections.Counter()
    seen = set()
    if returncode:
        problems["failed runs"] += 1
    for xml in files:
        for case in ET.parse(xml).findall("testcase"):
            name = case.attrib["name"]
            if not case.attrib["classname"].endswith(".CharacterImportPreviewTest") or name in seen:
                problems["unexpected or duplicate case"] += 1
            seen.add(name)
            if any(case.find(item) is not None for item in ("failure", "error", "skipped")):
                problems[name] += 1
    if len(seen) < 20:
        problems["missing cases"] += 1
    return problems


def campaign(label):
    if os.environ.get("GITHUB_ACTIONS") != "true" or label not in ("before", "after"):
        raise RuntimeError("Only run on the disposable Actions checkout")
    out = Path("build/flake-results") / label
    out.mkdir(parents=True, exist_ok=False)
    counts = collections.Counter()
    for index in range(1, 21):
        results = Path("app/build/test-results/testDebugUnitTest")
        if results.exists():
            shutil.rmtree(results)
        command = ["./gradlew", "--no-configuration-cache", "--max-workers=2", "--build-cache",
                   "-I", "etax/tools/ci36/shards.gradle", ":app:testDebugUnitTest",
                   "--rerun", "--tests", "*.CharacterImportPreviewTest"]
        proc = subprocess.run(command, check=False)
        files = sorted(results.glob("TEST-*.xml"))
        counts.update(read_trial(files, proc.returncode))
        for xml in files:
            shutil.copy(xml, out / f"{index}-{xml.name}")
        status = f"{index}/20 trials\n{dict(counts)}"
        print(label, status, flush=True)
        (out / "status.txt").write_text(status)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print(label, status, file=summary)
    return int(bool(counts))


if __name__ == "__main__":
    sys.exit(campaign(sys.argv[1]))
