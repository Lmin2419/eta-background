#!/usr/bin/env python3
"""Check CharacterHero.kt, CharacterDetailScreen.kt and EtaPreferenceStyle.kt dimensions.

Run against library49-character-hero-in-app on the 632vp preview display.
"""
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
        if key.startswith(("character-", "greeting-")):
            bounds = [float(v) / density for v in node["$rect"].split(",")]
            if bounds[3]:
                controls[key.removeprefix("character-")] = bounds
        for child in node.get("$children", []):
            visit(child)
    visit(data)
    return float(data["width"]) / density, controls


def row(page, key, height):
    x, _, size, measured = page[key]
    check(key + ".left", x, 16)
    check(key + ".width", size, width - 32)
    check(key + ".height", measured, height)


width, original = geometry("HeroDefault")
for name, index in (("HeroDefault", 0), ("HeroAlternative", 1), ("HeroChanged", 1)):
    _, page = geometry(name)
    x, y, w, h = page["avatar"]
    check(name + ".width", w, 132)
    check(name + ".height", h, 198)
    check(name + ".center", x + w / 2, width / 2)
    check(name + ".top", y - page["hero"][1], 12)
    for key in ("change-avatar", "detail-favorite"):
        check(key + ".width", page[key][2], 48)
        check(key + ".height", page[key][3], 48)
    check(name + ".cameraX", page["change-avatar"][0] + 48 - x - w, 10)
    check(name + ".cameraY", page["change-avatar"][1] + 48 - y - h, 10)
    check(name + ".name", page["detail-favorite"][1] - y - h, 20)
    check(name + ".button", page["start-chat"][1] - page["detail-favorite"][1] - 48, 20)
    check(name + ".bottom", page["use-persona"][1] - page["start-chat"][1] - 44, 20)
    row(page, "start-chat", 44)
    row(page, "use-persona", 62)
    row(page, "greetings", 200)
    row(page, "greeting-page-" + str(index), 200)
    start = page["greetings"][1]
    check(name + ".group", start - page["use-persona"][1] - 62 - 48, 16 + 4 + 18 + 6)
    check(name + ".topInset", page["greeting-selected-" + str(index)][1] - start, 16)
    check(name + ".check", page["greeting-selected-" + str(index)][2], 18)
    check(name + ".text", page["greeting-preview-" + str(index)][0], 32)
    check(name + ".dots", page["greeting-dots"][1] - start - 200, 10)
    check(name + ".diameter", page["greeting-dots"][3], 6)
    for key in ("hero", "avatar", "start-chat", "greetings"):
        check(name + "." + key + ".stable", page[key][1], original[key][1])
if errors:
    raise SystemExit("Difference of at least 2dp: " + ", ".join(errors))
