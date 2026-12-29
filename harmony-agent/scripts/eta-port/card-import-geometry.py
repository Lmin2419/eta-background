#!/usr/bin/env python3
"""Measure CharacterImportDialog.kt and MiuixDialogActions.kt on the actual import sheet."""
import json
from pathlib import Path
import sys

errors = []


def check(key, measured, expected):
    print(f"{key}: {measured:.1f} / {expected:.1f} dp")
    if abs(measured - expected) >= 2:
        errors.append(key)


def geometry(name):
    data = json.loads((Path(sys.argv[1]) / f"{name}-tree.json").read_text())
    density = float(data["$resolution"])
    controls = {}

    def visit(node):
        key = node.get("$attrs", {}).get("id", "")
        if key.startswith(("card-import-", "character-import-")):
            bounds = [float(v) / density for v in node["$rect"].split(",")]
            if bounds[3]:
                controls[key.split("-import-")[1]] = bounds
        for child in node.get("$children", []):
            visit(child)
    visit(data)
    return float(data["width"]) / density, float(data["height"]) / density, controls


_, _, menu = geometry("CardMenu")
for action in ("file", "link"):
    check(action + ".height", menu[action][3], 48)
    check(action + ".left", menu[action][0], menu["file"][0])

for name in ("CardCompatibility", "CardSameName"):
    width, height, page = geometry(name)
    for key in ("more",):
        check(key + ".width", page[key][2], 44)
        check(key + ".height", page[key][3], 44)
    rows = ["name", "format", "description"]
    if name == "CardSameName":
        rows.append("same-name")
    rows.extend(["compatibility", "macros", "html", "regex", "script"])
    last = page["info"][1]
    for key in rows:
        x, y, w, h = page[key]
        check(key + ".left", x, 20)
        check(key + ".width", w, width - 40)
        check(key + ".gap", y - last, 0 if key == "name" else 6)
        last = y + h
    check("info.height", page["info"][3], min(320, height * .42, last - page["info"][1]))
    for key in ("cancel", "save"):
        x, y, w, h = page[key]
        check(key + ".top", y, last + 16)
        check(key + ".width", w, (width - 48) / 2)
        check(key + ".height", h, 48)
    check("action.gap", page["save"][0] - page["cancel"][0] - page["cancel"][2], 8)

if errors:
    raise SystemExit("Differences >= 2 dp: " + ", ".join(errors))
