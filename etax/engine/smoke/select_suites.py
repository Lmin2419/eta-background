"""Select disposable AVDs. Always test everything on an unknown change or range."""
import json
import os
from pathlib import Path
import subprocess
import sys

ALL = ["launch", "root", "shell", "overlay", "pages", "recovery", "stress", "profile"]
DRIVER = ["overlay", "pages", "recovery", "stress"]
# Only activate the separate suite in a tree actually containing block 12's
# instrumentation entry and analyzer. The standalone block 0 branch does not.
driver_file = Path("app/src/androidTest/kotlin/io/github/mangi/eta/SmokeDriver.kt")
LEAK39 = (driver_file.is_file() and '"leak39" -> stressMemory39()' in driver_file.read_text() and
          Path("etax/tools/ci39/leak/analyze.py").is_file())
if LEAK39:
    ALL.append("leak39")
    DRIVER.append("leak39")

# Long tests run only in final integration, and only when the actual driver
# route and analyzer are present. Each fixture owns a disposable matrix job.
ENDURANCE_SUITES = ("endurance39-small", "endurance39-large")
ENDURANCE39 = (os.environ.get("GITHUB_REF_NAME") == "codex39/all" and
               driver_file.is_file() and '"endurance39" -> endurance39()' in driver_file.read_text() and
               Path("etax/tools/ci39/endurance/analyze.py").is_file())
if ENDURANCE39:
    ALL.extend(ENDURANCE_SUITES)
    DRIVER.extend(ENDURANCE_SUITES)


def suites_for_avd(base):
    # Changes private to a case should not evict another suite's running device.
    import re
    cmd = ["git", "show"]
    path = "etax/engine/smoke/avd.sh"
    def sections(text):
        parts = re.split(r"^  (root\|shell|launch|overlay|pages|recovery|stress|leak39|endurance39-small\|endurance39-large|profile|\*)\)\s*", text, flags=re.M)
        return dict(zip(["header", *parts[1::2]], parts[::2]))
    old, new = [sections(subprocess.check_output([*cmd, ref + ":" + path], text=True)) for ref in [base,"HEAD"]]
    if old.keys() != new.keys() or "header" not in new or "root|shell" not in new:
        return ALL
    changed = {key for key in old if old[key] != new[key]}
    if not changed or changed & {"*", "header"}:
        return ALL
    return [suite for suite in ALL if suite in changed
            or (suite in ("root","shell") and "root|shell" in changed)
            or (suite in ENDURANCE_SUITES and "endurance39-small|endurance39-large" in changed)]


def select(paths, base=None):
    selected = set()
    for path in paths:
        if path.startswith("etax/design/") and path.endswith(".md"):
            continue
        if path.endswith("/select_suites.py"):
            selected.add("launch")
        elif path.endswith("/avd.sh") and base:
            try:
                selected.update(suites_for_avd(base))
            except subprocess.CalledProcessError:
                return ALL
        elif path.startswith("etax/tools/ci39/leak/"):
            if LEAK39:
                selected.add("leak39")
        elif path.startswith("etax/tools/ci39/endurance/"):
            if ENDURANCE39:
                selected.update(ENDURANCE_SUITES)
        elif path.startswith("macrobenchmark/") or path.endswith("/profile_failure.py"):
            selected.add("profile")
        elif path == "app/src/test/java/VDriveAcceptedNodeTest.java":
            selected.update(("root", "shell"))
        elif path.startswith("app/src/androidTest/"):
            selected.update(DRIVER)
        elif path.endswith("/LegacySeed.kt"):
            selected.add("recovery")
        elif path.startswith("etax/engine/src/") or path.endswith(("/run.py", "/build_fixture.py")):
            selected.update(("root", "shell"))
        else:
            return ALL
    return [name for name in ALL if name in selected]


if __name__ == "__main__":
    if sys.argv[1] == "--all":
        suites = ALL
    else:
        diff = subprocess.run(["git", "diff", "--no-renames", "--name-only", sys.argv[1], "HEAD"],
                              capture_output=True, text=True)
        suites = ALL if diff.returncode else select(diff.stdout.splitlines(), sys.argv[1])
    print("suites=" + json.dumps(suites))
