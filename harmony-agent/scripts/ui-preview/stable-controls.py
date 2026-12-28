"""Compare actual SDK inspector rectangles between captures at each display setting."""
import argparse
import json
from pathlib import Path
import math

MODES = ('cover', 'unfolded', 'dark', 'font200')


def controls(tree, selected):
    found = {}
    pending = [tree]
    while pending:
        node = pending.pop()
        pending.extend(node.get('$children', []))
        key = node.get('$attrs', {}).get('id')
        if key not in selected:
            continue
        if key in found:
            raise ValueError(f'ambiguous control {key}')
        rect = tuple(map(float, node['$rect'].split(',')))
        if len(rect) != 4 or not all(map(math.isfinite, rect)) or min(rect[2:]) <= 0:
            raise ValueError(f'invalid rectangle {key} {rect}')
        found[key] = rect
    missing = set(selected) - found.keys()
    if missing:
        raise ValueError(f'missing controls {sorted(missing)}')
    return found


def compare(folder, states, ids):
    if len(states) < 2 or len(set(states)) != len(states) or not ids:
        raise ValueError('expected distinct states and at least one control')
    changed = []
    for mode in MODES:
        initial = {}
        for state in states:
            tree = folder / mode / (state + '-tree.json')
            rects = controls(json.loads(tree.read_text()), ids)
            if not initial:
                initial = rects
            for key in sorted(rects):
                if rects[key] != initial[key]:
                    changed.append((mode, state, key, initial[key], rects[key]))
        print(mode, initial)
    if changed:
        raise ValueError(f'controls moved {changed}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder', type=Path)
    parser.add_argument('--states', nargs='+', required=True)
    parser.add_argument('--ids', nargs='+', required=True)
    args = parser.parse_args()
    compare(args.folder, args.states, args.ids)
