#!/usr/bin/env python3
"""Measure the 200% PangHome sample (2 px/dp) against hub-chat-font200.png."""
import argparse
from PIL import Image

# Fixed non-overlapping regions in the empty Chinese conversation (412dp).
REGIONS = {
    'mark': (82, 740, 480, 753),
    'title': (36, 786, 753, 904),
    'placeholder': (54, 781, 904, 1020),
    'attach': (35, 135, 1020, 1156),
    'model': (138, 655, 1020, 1156),
    'send': (689, 793, 1020, 1156),
}


def measure(path, android):
    result = {}
    with Image.open(path) as source:
        pic = source.convert('L')
    # The Android gallery's 56dp header shifts centered content by 28dp.
    offset = 56 if android else 0
    for name, (x1, x2, start, end) in REGIONS.items():
        area = pic.crop((x1, start + offset, x2, end + offset))
        bounds = area.point(lambda v: 255 if v < 162 else 0).getbbox()
        if not bounds:
            raise ValueError(f'{path} missing {name}')
        a, b, c, d = bounds
        result[name] = ((a + x1) / 2, (b + d + 2 * start) / 4, (c - a) / 2, (d - b) / 2)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('android')
    parser.add_argument('harmony', nargs='+')
    args = parser.parse_args()
    reference = measure(args.android, True)
    maximum = 0
    for path in args.harmony:
        for name, measured in measure(path, False).items():
            error = max(abs(a - b) for a, b in zip(reference[name], measured))
            print(path, name, reference[name], measured, error, 'dp')
            maximum = max(maximum, error)
    print('Maximum difference', maximum, 'dp')
    return int(maximum > 2)


if __name__ == '__main__':
    raise SystemExit(main())
