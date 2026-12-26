"""Expand selected device checks. One AVD per job, no shared writable snapshots."""
import json
import sys

ANDROID_11 = ("launch", "pages", "overlay", "root", "shell", "recovery")


def jobs(branch, suites):
    result = [{"api": 36, "suite": suite} for suite in suites]
    if branch.startswith("codex42/"):
        result += [{"api": 30, "suite": suite} for suite in ANDROID_11 if suite in suites]
        if "pages" in suites:
            result.append({"api": 30, "suite": "vivo"})
        if "root" in suites and "shell" in suites:
            result.extend({"api": api, "suite": "accessibility"} for api in (30, 36))
    return result


if __name__ == "__main__":
    branch = sys.argv[1]
    suites = json.loads(sys.stdin.read().strip().removeprefix("suites="))
    print("suites=" + json.dumps(suites))
    print("devices=" + json.dumps(jobs(branch, suites)))
