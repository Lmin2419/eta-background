#!/usr/bin/env python3
"""Offline review of a bounded Eta task export. Never contact a device or execute text."""
import json
import os
import pathlib
import subprocess
import tempfile
import re
import sys

LIMIT = 4_000_000
STOPS = frozenset("DONE LIST_END PERMISSION_REQUIRED STILL_LOADING KEYBOARD_BLOCKING SENSITIVE GAVE_UP USER_MESSAGE LIMIT UNREADABLE MODEL_FAILED CONFUSED NO_CHANGE LOOPING OBSERVE_FAILED ACTION_FAILED".split())
EVENTS = STOPS | {"SKIPPED", "RETURNED", "UNCHANGED"}
ACTIONS = frozenset("tap type hold switch back wait open observe scroll".split())


def require(condition):
    if not condition:
        raise ValueError("invalid review")


def decode(data):
    require(0 < len(data) <= LIMIT)
    quoted = escaped = False
    depth = 0
    for byte in data:
        if escaped:
            escaped = False
        elif quoted and byte == 92:
            escaped = True
        elif byte == 34:
            quoted = not quoted
        elif not quoted and byte in (91, 123):
            depth += 1
            require(depth <= 9)
        elif not quoted and byte in (93, 125):
            depth -= 1
            require(depth >= 0)
    require(depth == 0 and not quoted)
    def unique(pairs):
        result = dict(pairs)
        require(len(result) == len(pairs))
        return result
    task = json.loads(data.decode("utf-8"), object_pairs_hook=unique)
    require(isinstance(task, dict) and task.get("format") == 1)
    steps = task["steps"]
    require(type(steps) is list and 1 <= len(steps) <= 48)
    for step in steps:
        require(step["decision"] in ACTIONS and step["result"] in EVENTS)
        require(type(step["ms"]) is int and 0 <= step["ms"] <= 86_400_000)
        require(type(step["nodes"]) is list and len(step["nodes"]) <= 100)
        for node in step["nodes"]:
            require(node["kind"] in {"label", "edit", "button", "list"})
            require(type(node["box"]) is list and len(node["box"]) <= 4)
            require(all(type(x) is int and 0 <= x <= 16384 for x in node["box"]))
            require(re.fullmatch(r"T[0-9]{1,5}|设置|搜索|返回|确定|", node["text"]))
    return task


def replay(data):
    task = decode(data)
    for number, frame in enumerate(task["steps"], start=1):
        code = frame["result"]
        if code in STOPS:
            require(code == task["stop"] and number == len(task["steps"]))
            return number, code
    require(task["stop"] == "DONE")
    return len(task["steps"]), "DONE"


def decide(data):
    """Use only a bounded copy. Never pass a filename or tool arguments from JSON to the shell."""
    task = decode(data)
    root = pathlib.Path(__file__).resolve().parents[2]
    report = root / "app/build/reports/decision-replay38.txt"
    with tempfile.TemporaryDirectory() as directory:
        sample = pathlib.Path(directory) / "review.json"
        sample.write_text(json.dumps(task, ensure_ascii=False), encoding="utf-8")
        report.unlink(missing_ok=True)
        result = subprocess.run(
            ["bash", "gradlew", "--offline", ":app:testDebugUnitTest", "--tests",
             "io.github.mangi.eta.agent.operate.DecisionReplay38Test.suppliedReviewOrLocalSample"],
            cwd=root, env=dict(os.environ, ETA_REVIEW_SAMPLE=str(sample)), check=False,
        )
        if result.returncode or not report.is_file():
            sys.exit("Replay unavailable. Build the offline Android unit test environment first.")
        print(report.read_text(encoding="utf-8"))


if __name__ == "__main__":
    try:
        rerun = len(sys.argv) == 3 and sys.argv[1] == "--decide"
        require(len(sys.argv) == 2 or rerun)
        path = pathlib.Path(sys.argv[-1])
        require(path.is_file() and not path.is_symlink())
        with path.open("rb") as source:
            data = source.read(LIMIT + 1)
        result = replay(data)
        print("step=%d stop=%s" % result)
        if rerun:
            decide(data)
    except (OSError, ValueError, TypeError, KeyError, RecursionError, OverflowError):
        sys.exit("Invalid or unsupported review")
