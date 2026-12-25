#!/usr/bin/env python3
"""Summarize only aggregate memory samples from a disposable stress run.

A curve describes observed samples, not cause, device battery life or a leak
verdict. Missing/duplicate samples and unexpected fields fail closed; no raw
heap, arbitrary strings, paths, object identifiers or screenshots are read.
"""
import argparse
import csv
import json
from pathlib import Path
from statistics import median
import sys

SCENES = ("browser", "preview", "conversation", "image", "assistant", "overlay")
ROUNDS = tuple(range(0, 61, 10))
METRICS = ("java_used_bytes", "native_alloc_bytes", "pss_kib", "attached_windows",
           "retired_activity_alive", "retired_view_alive")
FIELDS = {"schema", "scene", "round", "gc_requested", *METRICS}
MAX_BYTES = 256 * 1024


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate JSON field")
        result[key] = value
    return result


def read_samples(path):
    if path.stat().st_size > MAX_BYTES:
        raise ValueError("aggregate sample file exceeds size limit")
    groups = {}
    with path.open(encoding="utf8") as source:
        for line_number, line in enumerate(source, 1):
            try:
                sample = json.loads(line, object_pairs_hook=unique_object)
            except (ValueError, RecursionError):
                raise ValueError(f"invalid JSON at line {line_number}") from None
            if type(sample) is not dict or set(sample) != FIELDS:
                raise ValueError(f"unexpected aggregate fields at line {line_number}")
            scene, round_num = sample["scene"], sample["round"]
            if (sample["schema"] != 1 or type(sample["schema"]) is not int or
                    type(scene) is not str or scene not in SCENES or type(round_num) is not int or
                    round_num not in ROUNDS or sample["gc_requested"] is not True):
                raise ValueError(f"invalid sample identity at line {line_number}")
            for field in METRICS:
                value = sample[field]
                if field.startswith("retired_") and value is None:
                    continue  # not observable in this scene; not zero
                if type(value) is not int or value < 0 or value > 2**50:
                    raise ValueError(f"invalid metric at line {line_number}")
            by_round = groups.setdefault(scene, {})
            if round_num in by_round:
                raise ValueError(f"duplicate scene/round at line {line_number}")
            by_round[round_num] = sample
    return groups


def observed_tail(samples, metric):
    """No interpolation or arbitrary plateau threshold; report every point."""
    values = [samples[r][metric] for r in ROUNDS[-4:]]
    if any(v is None for v in values):
        return None
    steps = [b - a for a, b in zip(values, values[1:])]
    if all(step == 0 for step in steps):
        direction = "flat"
    elif all(step <= 0 for step in steps):
        direction = "non_increasing"
    elif all(step >= 0 for step in steps):
        direction = "non_decreasing"
    else:
        direction = "mixed"
    slopes = [(values[j] - values[i]) / ((j - i) * 10)
              for i in range(len(values)) for j in range(i + 1, len(values))]
    return {"points": values, "net_change": values[-1] - values[0],
            "min": min(values), "max": max(values), "direction": direction,
            "median_slope_per_round": median(slopes)}


def summarize(groups):
    report = {"scope": "disposable_emulator_aggregate_only", "scenes": {}}
    for scene in SCENES:
        samples = groups.get(scene, {})
        missing = [r for r in ROUNDS if r not in samples]
        entry = {"status": "unmeasured" if not samples else "partial" if missing else "complete_samples",
                 "missing_rounds": missing, "rounds": sorted(samples)}
        if not missing:
            entry["tail30"] = {metric: observed_tail(samples, metric) for metric in METRICS}
        report["scenes"][scene] = entry
    return report


def write_outputs(groups, report, destination):
    destination.mkdir(parents=True, exist_ok=True)
    (destination / "summary.json").write_text(json.dumps(report, ensure_ascii=True, indent=2) + "\n", encoding="utf8")
    with (destination / "samples.csv").open("w", encoding="utf8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=["scene", "round", *METRICS], extrasaction="ignore")
        writer.writeheader()
        for scene in SCENES:
            for _, row in sorted(groups.get(scene, {}).items()):
                writer.writerow(row)
    # Each measured metric has its own scale. Plot all actual rounds; partial
    # series show dots without a connecting line, so missing points never vanish.
    width, row_height = 720, 160
    panes = [(scene, metric, sorted(groups[scene].items())) for scene in SCENES if scene in groups
             for metric in METRICS if any(point[metric] is not None for point in groups[scene].values())]
    height = 48 + row_height * len(panes)
    parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
             '<rect width="100%" height="100%" fill="white"/>',
             '<text x="24" y="28" font-family="sans-serif" font-size="16">Observed aggregate samples (emulator)</text>']
    for i, (scene, metric, rows) in enumerate(panes):
        top = 48 + i * row_height
        points = [(r, row[metric]) for r, row in rows if row[metric] is not None]
        values = [v for _, v in points]
        minimum, maximum = min(values), max(values)
        span = max(1, maximum - minimum)
        coords = [(95 + r * 9, top + 112 - 72 * (v - minimum) / span) for r, v in points]
        parts.extend([f'<text x="24" y="{top+16}" font-size="13" font-family="sans-serif">{scene} / {metric}</text>',
                      f'<text x="24" y="{top+34}" font-size="10">min {minimum} max {maximum}</text>',
                      f'<path d="M95 {top+40}V{top+112}H635" stroke="#a0a0a0" fill="none"/>'])
        if [r for r, _ in points] == list(ROUNDS):
            parts.append('<polyline fill="none" stroke="#396a93" stroke-width="2" points="' + " ".join(f"{x:.1f},{y:.1f}" for x, y in coords) + '"/>')
        for (r, _), (x, y) in zip(points, coords):
            parts.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="3" fill="#396a93"/><text x="{x:.1f}" y="{top+133}" font-size="10" text-anchor="middle">{r}</text>')
    parts.append('</svg>')
    (destination / "curve.svg").write_text("\n".join(parts) + "\n", encoding="utf8")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("samples", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--require", choices=SCENES, nargs="+", required=True,
                        help="scenes actually expected in this run; do not hide partial scenes")
    args = parser.parse_args(argv)
    try:
        groups = read_samples(args.samples)
        report = summarize(groups)
        write_outputs(groups, report, args.out)
    except (OSError, ValueError):
        print("invalid or unreadable aggregate samples; no completion claim", file=sys.stderr)
        return 2
    incomplete = [scene for scene in set(args.require) | set(groups)
                  if report["scenes"][scene]["status"] != "complete_samples"]
    if incomplete:
        print("incomplete aggregate samples: " + ", ".join(sorted(incomplete)), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
