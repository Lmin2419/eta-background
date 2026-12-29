#!/usr/bin/env python3
"""Measure the WorldOpen and WorldEntry snapshots from library49-worldbook-in-app.

There is no Android gallery fixture of an expanded worldbook. Use the Android
CharacterWorldbookEditor, EtaFormField and EtaPreferenceStyle dimensions.
"""
import json
import sys
from pathlib import Path


def geometry(path):
    root = json.loads(path.read_text())
    density = float(root["$resolution"])
    controls = {}

    def visit(node):
        key = node.get("$attrs", {}).get("id", "")
        if key.startswith("world-"):
            rect = [float(n) / density for n in node["$rect"].split(",")]
            if rect[3]:
                controls[key[6:]] = rect
        for child in node.get("$children", []):
            visit(child)
    visit(root)
    return float(root["width"]) / density, controls


def check(name, actual, expected):
    delta = abs(actual - expected)
    print(f"{name}: {actual:.1f} / {expected:.1f} dp")
    if delta >= 2:
        differences.append(name)


differences = []
directory = Path(sys.argv[1])
width, book = geometry(directory / "WorldOpen-tree.json")
for key in ("open", "recursive", "add"):
    check(key + ".left", book[key][0], 16)
    check(key + ".width", book[key][2], width - 32)
for key in ("name", "depth", "budget"):
    # 16dp card inset, 16dp form inset, 2 gaps of 8dp and a 48dp clear button.
    content_width = width - 64 - 16 - 48
    check(key + ".left", book[key][0], 32 + content_width * .42 + 8)
    check(key + ".width", book[key][2], content_width * .58)
    check(key + ".clear", book[key + "-clear"][0], width - 32 - 48)
    check(key + ".row", book[key + "-clear"][3], 48)
check("depth.offset", book["depth"][1] - book["name"][1], 48)
check("budget.offset", book["budget"][1] - book["depth"][1], 48)
check("recursive.padding", book["recursive"][1] - book["budget-clear"][1] - 48, 8)
width, entry = geometry(directory / "WorldEntry-tree.json")
for key in ("entry-0", "content", "keys", "secondary", "selective", "constant", "before", "remove", "add"):
    side = 32 if key == "remove" else 16
    check(key + ".left", entry[key][0], side)
    check(key + ".width", entry[key][2], width - 2 * side)
for key in ("content", "keys", "secondary"):
    check(key + ".height", entry[key][3], 48)
for key in ("entry-0", "before"):
    check(key + ".height", entry[key][3], 10 + 22 + 2 + 18 + 10)
for key in ("remove", "add"):
    check(key + ".height", entry[key][3], 44)
check("remove.padding", entry["remove"][1] - entry["order"][1] - (48 + entry["order"][3]) / 2, 10)
check("add.gap", entry["add"][1] - entry["remove"][1] - entry["remove"][3], 10 + 8 + 8)
if differences:
    raise SystemExit("Differences of 2dp or more: " + ", ".join(differences))
