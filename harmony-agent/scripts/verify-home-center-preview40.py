"""Check actual scenario 48 inspector tree(s) for one centered greeting/editor group.
Run after real Previewer output; screenshot inspection is still required.
Usage: python3 scripts/verify-home-center-preview40.py <home-centered-tree.json> [<home-centered-return-tree.json>]
"""
import json
import sys
from pathlib import Path

def walk(node, parent=None):
    if isinstance(node, dict):
        yield node, parent
        for child in node.get("$children", []):
            yield from walk(child, node)
    elif isinstance(node, list):
        for child in node:
            yield from walk(child, parent)

def rect(node):
    result = [float(v) for v in node["$rect"].split(",")]
    if len(result) != 4 or result[2] <= 0 or result[3] <= 0:
        raise ValueError("invalid inspector rectangle")
    return result

def verify(tree):
    nodes = list(walk(tree))
    def unique(id):
        matches = [(node, parent) for node, parent in nodes if node.get("$attrs", {}).get("id") == id]
        if len(matches) != 1:
            raise AssertionError(f"{id}: expected exactly one node; found {len(matches)}")
        return matches[0]
    layout, _ = unique("pang-home-layout")
    greeting, greeting_parent = unique("pang-home-greeting")
    composer, composer_parent = unique("pang-home-composer-shell")
    editor, _ = unique("eta-composer")
    if greeting_parent is not layout or composer_parent is not layout:
        raise AssertionError("greeting and composer must be siblings in the same measured layout")
    if not any(n is editor for n, _ in walk(composer)):
        raise AssertionError("the only live editor must belong to the composer")
    lx, ly, lw, lh = rect(layout)
    gx, gy, gw, gh = rect(greeting)
    cx, cy, cw, ch = rect(composer)
    upper = gy - ly
    lower = ly + lh - (cy + ch)
    tolerance = 2.0  # Actual Previewer pixel rounding; no percentage-based relaxation.
    if abs(gx-lx)>tolerance or abs(cx-lx)>tolerance or abs(gw-lw)>tolerance or abs(cw-lw)>tolerance:
        raise AssertionError("greeting/composer widths are not the actual full page width")
    if abs(cy-(gy+gh)) > tolerance:
        raise AssertionError("greeting and composer are not adjacent")
    if upper <= 0 or lower <= 0 or abs(upper-lower) > tolerance:
        raise AssertionError(f"unbalanced actual outer whitespace: upper={upper:g}px lower={lower:g}px")
    return upper, lower

def main():
    if len(sys.argv) < 2:
        print(__doc__, file=sys.stderr)
        return 2
    for path in sys.argv[1:]:
        try:
            top, bottom = verify(json.loads(Path(path).read_text()))
        except (AssertionError, KeyError, ValueError, TypeError) as error:
            print(f"FAIL {path}: {error}", file=sys.stderr)
            return 1
        print(f"PASS {path}: upper={top:g}px lower={bottom:g}px; exactly one live editor")
    return 0

if __name__ == "__main__":
    sys.exit(main())
