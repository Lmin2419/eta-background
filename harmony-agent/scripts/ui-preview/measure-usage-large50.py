#!/usr/bin/env python3
"""Measure the 200% weekly usage gallery at 411 × 896dp, density 2."""
import argparse
from PIL import Image

# Android's 56dp gallery heading is outside the app. The regions contain the full
# horizontal text run, including both labels and values on the three metric rows.
BANDS = (
    ('back', 0, 48),
    ('title', 48, 101),
    ('today', 101, 137),
    ('total', 137, 187),
    ('input', 187, 228),
    ('output', 228, 265),
    ('cache', 265, 301),
    ('runs', 301, 344),
    ('week', 364, 407),
    ('chart-table', 407, 463),
    ('selected', 463, 506),
    ('selected-bar', 513, 636),
    ('weekdays', 636, 686),
    ('models', 686, 741),
    ('first-model', 749, 823),
)


def measure(path, android):
    with Image.open(path) as src:
        if src.size != (822, 1792):
            raise ValueError(f'Unexpected dimensions for {path} {src.size}')
        pic = src.convert('L')
    header = 112 if android else 0
    result = {}
    for label, top, bottom in BANDS:
        area = pic.crop((0, header+2*top, pic.width, header+2*bottom))
        bounds = area.point(lambda v: 255 if v < 119 else 0).getbbox()
        if not bounds:
            raise ValueError(f'Missing {label} in {path}')
        x1, y1, x2, y2 = bounds
        result[label] = (x1/2, top+(y1+y2)/4, (x2-x1)/2, (y2-y1)/2)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('android')
    parser.add_argument('harmony')
    args = parser.parse_args()
    reference = measure(args.android, True)
    actual = measure(args.harmony, False)
    maximum = 0
    for name, a in reference.items():
        b = actual[name]
        error = max(abs(x-y) for x, y in zip(a, b))
        print(name, a, b, error, 'dp')
        maximum = max(maximum, error)
    print('Maximum difference', maximum, 'dp')
    return int(maximum > 2)


if __name__ == '__main__':
    raise SystemExit(main())
