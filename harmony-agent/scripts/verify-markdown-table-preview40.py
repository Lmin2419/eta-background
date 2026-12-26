"""Verify table-width/alignment contracts against the actual scenario 37 inspector
JSON. No fixed screen or invented glyph coordinates. The screenshot still needs
human inspection to verify the visual alignment; this checks the layout cause.
Usage: python3 scripts/verify-markdown-table-preview40.py <native-markdown-table-tree.json>
"""
import json
import sys
from pathlib import Path

EXPECTED = {"Item": "Start", "Count": "End", "Note": "Start", "Native row A": "Start",
            "Native row B": "Start", "12": "End", "34": "End"}

def walk(node, parent=None):
    if isinstance(node, dict):
        yield node, parent
        for child in node.get("$children", []):
            yield from walk(child, node)
    elif isinstance(node, list):
        for child in node:
            yield from walk(child, parent)

def rect(node):
    return [float(v) for v in node["$rect"].split(",")]

def vp(value):
    if not value.endswith("vp"):
        raise ValueError("unexpected geometry unit")
    return float(value[:-2])

def main():
    tree = json.loads(Path(sys.argv[1]).read_text())
    errors, found = [], set()
    for node, parent in walk(tree):
        if node.get("$type") != "Text" or not parent or parent.get("$type") != "Column":
            continue
        attrs, p = node.get("$attrs", {}), parent.get("$attrs", {})
        label = attrs.get("content")
        if label not in EXPECTED or "padding" not in p or "borderWidth" not in p:
            continue
        found.add(label)
        x, _, w, _ = rect(node)
        px, _, pw, _ = rect(parent)
        density = pw / vp(p["width"])
        pad = json.loads(p["padding"])
        left, right = vp(pad["left"]) * density, vp(pad["right"]) * density
        # The renderer can account for the 0.5vp stroke either inside or
        # outside padding; allow that real border + 1vp pixel rounding.
        tolerance = (vp(p["borderWidth"]) + 1) * density
        if attrs.get("textAlign") != "TextAlign." + EXPECTED[label]:
            errors.append(f"{label}: wrong alignment {attrs.get('textAlign')}")
        expected_width = pw - left - right
        if abs(w - expected_width) > 2 * tolerance or abs(x - (px + left)) > tolerance:
            errors.append(f"{label}: Text x/width={x:g}/{w:g}, available inner x/width={px+left:g}/{expected_width:g}")
        print(f"{label}: actual Text width {w:g}, parent inner {expected_width:g}, {attrs.get('textAlign')}")
    if set(EXPECTED) != found:
        errors.append("missing fixture cells: " + str(sorted(set(EXPECTED) - found)))
    if errors:
        for error in errors:
            print(error, file=sys.stderr)
        return 1
    print("PASS: actual text layout fills cells and keeps declared GFM alignment; inspect glyph screenshot separately")
    return 0

if __name__ == "__main__":
    sys.exit(main())
