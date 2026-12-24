"""Select disposable AVDs. Always test everything on an unknown change or range."""
import json
import subprocess
import sys

ALL = ["launch", "root", "shell", "overlay", "pages", "recovery", "stress", "profile"]
DRIVER = ["overlay", "pages", "recovery", "stress"]


def select(paths):
    selected = set()
    for path in paths:
        if path.startswith("etax/design/36/") and path.endswith(".md"):
            continue
        if path.startswith("macrobenchmark/"):
            selected.add("profile")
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
    diff = subprocess.run(["git", "diff", "--no-renames", "--name-only", sys.argv[1], "HEAD"],
                          capture_output=True, text=True)
    suites = ALL if diff.returncode else select(diff.stdout.splitlines())
    print("suites=" + json.dumps(suites))
