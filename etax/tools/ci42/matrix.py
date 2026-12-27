"""Expand selected device checks. One AVD per job, no shared writable snapshots."""
import json
from pathlib import Path
import sys

ANDROID_11 = ("launch", "pages", "overlay", "root", "shell", "recovery")


ANDROID_17 = ("launch", "pages", "overlay", "accessibility", "wireless", "vivo",
              "root", "shell", "ops-root", "ops-shell", "accessops")
POWER = ("power", "power-boot", "power-exceptions", "power-audio", "wake-ui")


LONG_TESTS = {
    # One uninterrupted 30-round window check, two full five-minute seeds per
    # monkey job, and one uninterrupted 10+60-round run per leak scene.
    "stress": ["stress-preview", *(f"stress-{n}-{n+1}" for n in range(361, 371, 2))],
    "leak39": ["leak39-" + name for name in ("browser", "preview", "conversation", "image", "assistant")],
}


def split_long_tests(rows):
    return [{"api": r["api"], "suite": suite} for r in rows
            for suite in LONG_TESTS.get(r["suite"], [r["suite"]])]


def jobs(branch, suites):
    if branch == "codex43/6":
        return split_long_tests([{"api": api, "suite": s} for s in suites
                                 for api in ((36, 37) if s in ("root", "shell", "ops-root", "ops-shell", "manual-root", "manual-shell") else (36,))])
    if branch in ("codex43/1", "codex43/3") and suites == ["overlay"]:
        return [{"api": api, "suite": "overlay"} for api in (36, 37)]
    if branch == "codex42/10" and suites == ["power"]:
        probes = [{"api": 37, "suite": suite} for suite in POWER]
        if Path("etax/engine/power.sh").is_file():
            probes.extend({"api": api, "suite": "watch"} for api in (36, 37))
        return probes
    result = [{"api": 36, "suite": suite} for suite in suites]
    if branch.startswith("codex42/") or branch == "codex43/all":
        result += [{"api": 30, "suite": suite} for suite in ANDROID_11 if suite in suites]
        if "recovery" in suites:
            # The last pre-retirement app has minSdk 33. Keep the two other upgrade fixtures as well.
            result.append({"api": 36, "suite": "retirement"})
        if "pages" in suites:
            result.append({"api": 30, "suite": "vivo"})
        if "root" in suites and "shell" in suites:
            result.extend({"api": api, "suite": "accessibility"} for api in (30, 36))
            result.append({"api": 30, "suite": "exam39"})
            # Run independently: a known Recents or stress failure must not swallow these checks.
            result.extend({"api": api, "suite": suite} for api in (30, 36)
                          for suite in ("ops-root", "ops-shell", "accessops"))
    if branch in ("codex42/all", "codex43/all") and "launch" in suites:
        result.extend({"api": 37, "suite": suite} for suite in POWER + ANDROID_17)
        result.extend({"api": api, "suite": "watch"} for api in (36, 37))
        if "recovery" in suites:
            result.append({"api": 37, "suite": "retirement"})
    if branch == "codex43/all" and "root" in suites and "shell" in suites:
        result.extend({"api": api, "suite": suite} for api in (36, 37) for suite in ("manual-root", "manual-shell"))
    return split_long_tests(result) if branch == "codex43/all" else result


if __name__ == "__main__":
    branch = sys.argv[1]
    suites = json.loads(sys.stdin.read().strip().removeprefix("suites="))
    print("suites=" + json.dumps(suites))
    print("devices=" + json.dumps(jobs(branch, suites)))
