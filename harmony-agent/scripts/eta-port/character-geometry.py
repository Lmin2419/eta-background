#!/usr/bin/env python3
"""Check CharacterEditorScreen.kt, EtaFormField.kt and EtaPreferenceStyle.kt dimensions.

Run against library49-character-editor-in-app on the 632vp preview display.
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
        if key.startswith("character-"):
            bounds = [float(v) / density for v in node["$rect"].split(",")]
            if bounds[3]:
                controls[key[10:]] = bounds
        for child in node.get("$children", []):
            visit(child)
    visit(data)
    return float(data["width"]) / density, controls


def row(page, key, height):
    x, _, size, measured = page[key]
    check(key + ".left", x, 16)
    check(key + ".width", size, width - 32)
    check(key + ".height", measured, height)


def field(page, name):
    size = width - 2 * (16 + 16 + 8) - 48
    check(name + ".x", page[name][0], 32 + size * .42 + 8)
    check(name + ".width", page[name][2], size * .58)
    check(name + ".clear", page[name + "-clear"][2], 48)
    check(name + ".height", page[name + "-clear"][3], 48)


width, draft = geometry("CharacterGreeting")
field(draft, "name")
row(draft, "field-first_mes", 62)
row(draft, "advanced", 62)
row(draft, "greeting-add", 48)
row(draft, "save", 44)
check("alternate.left", draft["greeting-0"][0], 32)
check("alternate.top", draft["greeting-0"][1] - draft["field-first_mes"][1] - 62, 4)
check("alternate.bottom", draft["greeting-add"][1] - draft["greeting-0"][1] - draft["greeting-0"][3], 4)
check("remove.width", draft["greeting-remove-0"][2], 44)
check("remove.height", draft["greeting-remove-0"][3], 44)
check("remove.right", width - draft["greeting-remove-0"][0] - 44, 16 + 4)
_, details = geometry("CharacterAdvanced")
for key in ("scenario", "mes_example", "system_prompt", "creator_notes"):
    row(details, "field-" + key, 48)
for key in ("personality", "post_history_instructions", "tags"):
    row(details, "field-" + key, 62)
for key in ("creator", "character_version"):
    field(details, "field-" + key)
if errors:
    raise SystemExit("Difference of at least 2dp: " + ", ".join(errors))
