#!/usr/bin/env python3
"""Dimensions from SpeechAccountVoiceSheet, EtaSheet, EtaSearchField and EtaSegmented.kt.

The sample has three voices, a two-line detail for River and a single line
for the two remaining voices. Measure the actual sheet, including its inset.
"""
import json
from pathlib import Path
import sys

errors = []


def check(key, actual, expected):
    print(f"{key}: {actual:.1f} / {expected:.1f} dp")
    if abs(actual - expected) >= 2:
        errors.append(key)


data = json.loads((Path(sys.argv[1]) / "AccountVoices-tree.json").read_text())
density = float(data["$resolution"])
rect = {}


def collect(node):
    name = node.get("$attrs", {}).get("id", "")
    if name.startswith("account-"):
        bounds = [float(n) / density for n in node["$rect"].split(",")]
        if bounds[3]:
            rect[name[8:]] = bounds
    for child in node.get("$children", []):
        collect(child)


collect(data)
width = float(data["width"]) / density
height = float(data["height"]) / density
content = min(width, 600) - 16
left = (width - content) / 2
check("list.left", rect["list"][0], left)
check("list.width", rect["list"][2], content)
check("list.bottom", height - sum(rect["list"][1::2]), 16 + 8)
check("header.close", rect["close"][3], 44)
check("search.left", rect["search-box"][0], left + 16)
check("search.icon", rect["search"][0] - rect["search-box"][0], 14 + 20 + 8)
check("search.height", rect["search-box"][3], 44)
check("search.action", rect["refresh"][0] - rect["search-box"][0] - rect["search-box"][2], 8)
check("search.right", width - rect["refresh"][0] - rect["refresh"][2], left + 16)
check("categories.height", rect["categories"][3], 44)
check("categories.left", rect["categories"][0], left + 16)
check("categories.vertical", rect["categories"][1] - sum(rect["search-box"][1::2]), 8 + 4)
check("categories.bottom", rect["list"][1] - sum(rect["categories"][1::2]), 4)
for key in ["voice-voice-river", "voice-voice-mist", "voice-Kore"]:
    check(key + ".width", rect[key][2], content)
    check(key + ".height", rect[key][3], 10 + 22 + 2 + (36 if key.endswith("river") else 18) + 10)
if errors:
    raise SystemExit("Difference of at least 2dp: " + ", ".join(errors))
