"""Check Word paging, dismissal and failure against real inspector dumps at density 320."""
import argparse
import json
import math
from pathlib import Path

BODY = 'pang-attachment-page'
CLOSE = 'pang-attachment-close'
PREV, NEXT = 'attachment-previous', 'attachment-advance'
POSITION = 'attachment-page-position'


def inspect(tree):
    stack = [json.loads(tree.read_text(encoding='utf-8'))]
    items = {}
    while stack:
        node = stack.pop()
        stack.extend(node.get('$children', []))
        attrs = node.get('$attrs', {})
        key = attrs.get('id')
        if key not in (BODY, CLOSE, PREV, NEXT, POSITION):
            continue
        rect = tuple(map(float, node['$rect'].split(',')))
        if key in items or len(rect) != 4 or min(rect[2:]) <= 0 or not all(map(math.isfinite, rect)):
            raise ValueError(f'{tree}: invalid or duplicate {key}')
        if key in (CLOSE, PREV, NEXT) and min(rect[2:]) < 96:
            raise ValueError(f'{tree}: control smaller than 48vp {key} {rect}')
        items[key] = (rect, attrs)
    return items


def verify(folder):
    if json.loads((folder / 'result.json').read_text())['ok'] is not True:
        raise ValueError(f'{folder}: scenario failed')
    baseline = {}
    for name in ('WordStart', 'WordEnd', 'WordReopened', 'WordCorrupt'):
        tree = folder / (name + '-tree.json')
        items = inspect(tree)
        if items[CLOSE][1]['enabled'] is not True:
            raise ValueError(f'{tree}: cannot close')
        for key, (rect, _) in items.items():
            # The text on the last page is shorter. Its origin and width must stay fixed.
            bounds = rect[:3] if key == BODY else rect
            if baseline.setdefault(key, bounds) != bounds:
                raise ValueError(f'{tree}: {key} moved from {baseline[key]} to {bounds}')
        if name == 'WordCorrupt':
            if set(items) != {CLOSE}:
                raise ValueError(f'{tree}: leaked controls or body of previous document')
            continue
        first = name == 'WordStart'
        if items[PREV][1]['enabled'] is not (not first) or items[NEXT][1]['enabled'] is not first:
            raise ValueError(f'{tree}: wrong paging direction')
        text = items[BODY][1]['content']
        if first:
            if '¶1 Line 01' not in text or '¶20 Line 20' not in text or '¶21 Line 21' in text:
                raise ValueError(f'{tree}: incorrect first page')
        elif text.strip() != '¶21 Line 21':
            raise ValueError(f'{tree}: incorrect last page')
        if items[POSITION][1]['content'] != f'第 {1 if first else 21} 段，共 21 段':
            raise ValueError(f'{tree}: incorrect paragraph position')
    print(folder.name, baseline)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('captures', type=Path)
    root = parser.parse_args().captures
    for mode in ('cover', 'unfolded', 'dark', 'font200'):
        verify(root / mode)
