#!/usr/bin/env python3
"""Summarize the independent synthetic endurance39 component measurements.

Every row is an observed completed round. Main-process memory is not artifact
process memory. Latencies are semantic-ready wall clock, not device FPS.
"""
import argparse
import csv
import json
import math
from pathlib import Path
from statistics import median
import sys

VARIANTS = ("small", "large")
ROUNDS = 200
LATENCIES = ("conversation_first_ms", "conversation_second_ms", "image_open_ms",
             "image_close_ms", "local_web_open_ms", "local_web_return_ms", "conversation_return_ms")
MEMORY = ("main_java_used_bytes", "main_native_alloc_bytes", "main_pss_kib", "main_attached_windows")
METRICS = LATENCIES + MEMORY
FIELDS = {"schema", "fixture", "round", *METRICS}
MAX_BYTES = 256 * 1024


def unique_object(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError("duplicate JSON field")
        obj[key] = value
    return obj


def read_samples(path, fixture):
    if path.stat().st_size > MAX_BYTES:
        raise ValueError("aggregate sample file exceeds size limit")
    rows = []
    with path.open(encoding="utf8") as stream:
        for line_number, line in enumerate(stream, 1):
            try:
                row = json.loads(line, object_pairs_hook=unique_object)
            except (ValueError, RecursionError):
                raise ValueError(f"invalid JSON at round {line_number}") from None
            if type(row) is not dict or set(row) != FIELDS:
                raise ValueError(f"unexpected aggregate fields at round {line_number}")
            if (type(row["schema"]) is not int or row["schema"] != 1 or row["fixture"] != fixture or
                type(row["round"]) is not int or row["round"] != line_number or line_number > ROUNDS):
                raise ValueError(f"unexpected fixture or nonsequential round {line_number}")
            if any(type(row[key]) is not int or row[key] < 0 or row[key] > 2**50 for key in METRICS):
                raise ValueError(f"invalid measured metric at round {line_number}")
            if row["main_attached_windows"] < 1 or (rows and row["main_attached_windows"] != rows[0]["main_attached_windows"]):
                raise ValueError(f"attached windows differ from initial completed round at round {line_number}")
            rows.append(row)
    return rows


def latency(values):
    ordered = sorted(values)
    return {"median_ms": median(ordered), "p95_ms": ordered[math.ceil(.95 * len(ordered)) - 1],
            "samples": len(ordered)}


def summarize(rows, fixture):
    complete = len(rows) == ROUNDS
    result = {"schema": 1, "fixture": fixture, "status": "complete_samples" if complete else "partial",
              "completed_rounds": len(rows), "missing_rounds": list(range(len(rows) + 1, ROUNDS + 1)),
              "kind": "local component semantic-ready wall-clock and main process memory; not device FPS or total app memory"}
    if rows:
        result["observed_latency"] = {key: latency([row[key] for row in rows]) for key in LATENCIES}
        result["observed_memory"] = {key: {"first": rows[0][key], "last": rows[-1][key],
                                                 "min": min(row[key] for row in rows),
                                                 "max": max(row[key] for row in rows),
                                                 "net_change": rows[-1][key] - rows[0][key]} for key in MEMORY}
    if complete:
        # Fixed first/last 20 cohorts, never chosen for good-looking values.
        result["first20_latency"] = {key: latency([row[key] for row in rows[:20]]) for key in LATENCIES}
        result["last20_latency"] = {key: latency([row[key] for row in rows[-20:]]) for key in LATENCIES}
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("--fixture", choices=VARIANTS, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args(argv)
    try:
        rows = read_samples(args.source, args.fixture)
        result = summarize(rows, args.fixture)
        args.out.mkdir(parents=True, exist_ok=True)
        (args.out / "summary.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf8")
        with (args.out / "samples.csv").open("w", newline="", encoding="utf8") as stream:
            writer = csv.DictWriter(stream, fieldnames=["schema", "fixture", "round", *METRICS])
            writer.writeheader()
            writer.writerows(rows)
        return 0 if result["completed_rounds"] == ROUNDS else 1
    except (OSError, ValueError) as error:
        print(f"invalid endurance aggregate: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
