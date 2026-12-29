#!/usr/bin/env python3
"""Measure SpeechVoiceFields.kt and SpeechConnectionFields.kt on 632vp.
Pass the output folder of media49-voice-presets-in-app as the only argument.
"""
import json
from pathlib import Path
import sys

errors = []


def check(key, value, target):
    if abs(target - value) >= 2:
        errors.append(key)
    print(f"{key}: {value:g} / {target:.1f}dp")


def geometry(name):
    data = json.loads((Path(sys.argv[1]) / f"{name}-tree.json").read_text())
    density = float(data["$resolution"])
    page = {}

    def visit(node):
        key = node.get("$attrs", {}).get("id", "")
        if key.startswith("speech-"):
            bounds = [float(v) / density for v in node["$rect"].split(",")]
            if bounds[3]:
                page[key[7:]] = bounds
        for child in node.get("$children", []):
            visit(child)
    visit(data)
    return float(data["width"]) / density, page


def field(name, value, clear=True):
    # The two sides of SpeechField share the width after 16dp inner
    # insets, 16dp card margins, an 8dp gap and the optional action.
    available = width - 64 - 8 - (56 if clear else 0)
    check(name + ".x", value[0], 32 + available * .42 + 8)
    check(name + ".width", value[2], available * .58)


for name in ("QwenSpeaker", "QwenAdvanced", "DoubaoGeneration", "DoubaoLegacy", "VoiceManual", "EmptyVoice"):
    width, page = geometry(name)
    field(name + ".key", page["tts-key"])
    field(name + ".voice", page["tts-voice"])
    picker = page["voice-picker"]
    check(name + ".left", picker[0], 32)
    check(name + ".height", picker[3], 48)
    check(name + ".spacing", page["tts-voice"][0] - picker[0] - picker[2], 8)
    clear = page["tts-voice-clear"]
    check(name + ".clear", clear[2], 48)
    check(name + ".clearHeight", clear[3], 48)
    check(name + ".right", width - clear[0] - clear[2], 32)
    if name.startswith("Doubao"):
        field(name + ".appId", page["tts-app-id"], False)
        check(name + ".keyGap", page["tts-app-id"][1] - page["tts-key"][1], 48 + 12)
        field(name + ".model", page["tts-model"])
        field(name + ".subModel", page["tts-sub-model"], False)
        check(name + ".modelGap", page["tts-sub-model"][1] - page["tts-model"][1], 48 + 12)
    if name == "QwenAdvanced":
        field(name + ".customUrl", page["tts-url"], False)
if errors:
    raise SystemExit("Differences of 2dp or more: " + ", ".join(errors))
