"""Check paired emulator runs and expose only measured values, never traces."""
import hashlib
import json
import math
from pathlib import Path
import statistics
import sys


def exactly_one(directory, pattern):
    found = list(directory.glob(pattern))
    if len(found) != 1:
        raise ValueError(f"{directory.name} expects one {pattern}, found {len(found)}")
    return found[0]


def read_mode(directory):
    report = json.loads(exactly_one(directory, "*benchmarkData.json").read_text())
    data = {b["name"]: b for b in report["benchmarks"]}
    out = {}
    for name, metric in (("coldStartup", "timeToInitialDisplayMs"),
                         ("openLongConversation", "timeToInitialDisplayMs"),
                         ("openLongConversation", "frameDurationCpuMs"),
                         ("scrollLongConversation", "frameDurationCpuMs")):
        b = data[name]
        if metric == "timeToInitialDisplayMs":
            runs = b["metrics"][metric]["runs"]
            value = statistics.median(runs)
        else:
            series = b["sampledMetrics"][metric]
            runs = series["runs"]
            value = series["P50"]
            p90 = series["P90"]
            if not math.isfinite(p90) or p90 < value:
                raise ValueError(f"Invalid P90 for {name}/{metric}")
            out[name + "." + metric + ".P90"] = round(p90, 3)
        if len(runs) != 5 or not math.isfinite(value) or value <= 0:
            raise ValueError(f"Incomplete result for {name}/{metric}")
        out[name + "." + metric] = round(value, 3)
    for metric, values in data["scrollLongConversation"]["metrics"].items():
        if metric.startswith("memory"):
            runs = values["runs"]
            if len(runs) != 5 or not all(math.isfinite(x) and x >= 0 for x in runs):
                raise ValueError(f"Incomplete memory result for {metric}")
            out["scrollLongConversation." + metric] = statistics.median(runs)
    return out


def summarize(directory):
    profile = exactly_one(directory / "collect", "*baseline-prof.txt").read_bytes()
    if b"Lio/github/mangi/eta/ui/MainActivity;" not in profile:
        raise ValueError("No application startup rule in profile")
    return {
        "comparison": "emulator only, existing bundled profile vs none. New rules not measured",
        "collectedRulesSha256": hashlib.sha256(profile).hexdigest(),
        "ruleLines": len(profile.splitlines()),
        "none": read_mode(directory / "none"),
        "bundled": read_mode(directory / "bundled"),
    }


if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1])), indent=2))
