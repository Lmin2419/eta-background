#!/usr/bin/env python3
"""Offline review of a bounded Eta task export. Never contact a device or execute text."""
import json
import pathlib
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


if __name__ == "__main__":
    try:
        require(len(sys.argv) == 2)
        path = pathlib.Path(sys.argv[1])
        require(path.is_file() and not path.is_symlink())
        with path.open("rb") as source:
            result = replay(source.read(LIMIT + 1))
        print("step=%d stop=%s" % result)
    except (OSError, ValueError, TypeError, KeyError, RecursionError, OverflowError):
        sys.exit("Invalid or unsupported review")
