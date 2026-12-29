#!/usr/bin/env python3
"""Measure the Android SpeechApiKeyConnectionSection / EtaFormField dimensions.

The Android test gallery doesn't include a provider detail view. Read each
field's actual native bounds from the media49-tts-providers-in-app test.
"""
import json
from pathlib import Path
import sys

errors = []


def check(name, actual, expected):
    print(f"{name}: {actual:.1f} / {expected:.1f} dp")
    if abs(actual - expected) >= 2:
        errors.append(name)


def measure(page):
    data = json.loads((Path(sys.argv[1]) / f"{page}-tree.json").read_text())
    density = float(data["$resolution"])
    fields = {}

    def collect(node):
        key = node.get("$attrs", {}).get("id", "")
        if key.startswith("speech-tts-"):
            bounds = [float(n) / density for n in node["$rect"].split(",")]
            if bounds[3] > 0:
                fields[key[11:]] = bounds
        for child in node.get("$children", []):
            collect(child)

    collect(data)
    width = float(data["width"]) / density
    previous = None
    for name, action in [("key", "reveal"), ("url", "clear"), ("model", "clear"), ("voice", "clear")]:
        stable = page + "." + name
        # 16dp card inset, 16dp form inset, 2 gaps of 8dp and a 48dp action.
        content = width - 2 * (16 + 16 + 8) - 48
        field = fields[name]
        button = fields[name + "-" + action]
        check(stable + ".x", field[0], 32 + content * .42 + 8)
        check(stable + ".width", field[2], content * .58)
        check(stable + ".action.x", button[0], width - 32 - 48)
        check(stable + ".action.width", button[2], 48)
        check(stable + ".action.height", button[3], 48)
        # Voice opens a new card after the provider note and section title.
        if previous and name != "voice":
            check(stable + ".gap", button[1] - previous[1] - previous[3], 12)
        previous = button


measure("SpeakerGemini")
if errors:
    raise SystemExit("Differences of 2dp or more: " + ", ".join(errors))
