#!/usr/bin/env python3
"""Compare ArkUI grid bounds with bc970716 CharacterGridDeviceModeTest captures.

The Android screenshot includes a 128 px activity title strip above the tested
composable. Previewer starts at the composable. Both captures use xhdpi.
"""
from pathlib import Path
import sys
import json
from PIL import Image

errors = []


def check(key, actual, expected):
    print(f"{key}: {actual:.1f} / {expected:.1f} dp")
    if abs(actual - expected) >= 2:
        errors.append(key)


def bounds(data):
    controls = {}
    density = float(data["$resolution"])

    def visit(node):
        key = node.get("$attrs", {}).get("id", "")
        if key.startswith("character-"):
            values = [float(v) / density for v in node["$rect"].split(",")]
            if values[3]:
                controls[key.removeprefix("character-")] = values
        for child in node.get("$children", []):
            visit(child)

    visit(data)
    return controls


def span(img, x, y, vertical):
    def color(i):
        return img.getpixel((x, i) if vertical else (i, y))
    center = y if vertical else x
    start = last = center
    while start > 0 and color(start-1) == color(center):
        start -= 1
    while last + 1 < img.size[int(vertical)] and color(last+1) == color(center):
        last += 1
    return start / 2, (last+1-start) / 2


for name in sys.argv[2:]:
    path = Path(name)
    theme = path.stem.lower().replace("-tree", "").replace("grid", "")
    img = Image.open(Path(sys.argv[1]) / f"role-grid-{theme}.png").convert("RGB")
    assert img.size == (1680, 2000)
    page = bounds(json.loads(path.read_text()))
    x, y, _, h = page["search"]
    check(theme + ".search.left", x, 78)
    check(theme + ".search.y", y, 60)
    check(theme + ".search.height", h, 60 if theme == "font200" else 44)
    # Android tile centers are unsafe color probes due to the monogram and
    # favorite icon. Sample between the left edge and the monogram instead.
    cols = 2 if theme == "font200" else 4
    first_y = 392 if cols == 2 else 360
    first_x, w = span(img, 150, first_y + 160, False)
    top, height = span(img, 148, first_y + 140, True)
    # Use the transition into the background below the portrait. For the
    # normal text size the name may interrupt a column of the same color.
    for probe in range(150, 326):
        start, end = span(img, probe, first_y + 160, True)
        if start == top:
            height = max(height, end)
    check(theme + ".aspect", height, w * 1.5)
    for i in range(2 if cols == 2 else 5):
        x, y, width, h = page["card-role-fixture-" + str(i+1)]
        check(theme + str(i) + ".left", x, first_x + i % cols * (w + 12))
        check(theme + str(i) + ".top", y, top - 64 + i // cols * (height + 12))
        check(theme + str(i) + ".width", width, w)
        check(theme + str(i) + ".height", h, height)
        fx, fy, fw, fh = page["grid-favorite-role-fixture-" + str(i+1)]
        check(theme + str(i) + ".favorite.right", x + width - fx - fw, 6)
        check(theme + str(i) + ".favorite.top", fy - y, 6)
        check(theme + str(i) + ".favorite.height", fh, 48)
    if cols == 4:
        check(theme + ".create.left", page["add-tile"][0], first_x + w + 12)
        check(theme + ".import.height", page["import-tile"][3], 46)
        check(theme + ".import.bottom", sum(page["import-tile"][1::2]), top - 64 + height * 2 + 12)
        x, y, width, h = page["persona-group"]
        check(theme + ".persona.left", x, first_x)
        check(theme + ".persona.top", y, 718)
        check(theme + ".persona.height", h, 66)

if errors:
    raise SystemExit("Differences >= 2dp: " + ", ".join(errors))
