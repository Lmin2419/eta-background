"""Measure the nine links in SettingsCategoryScreensTest.homeUnfolded (800x900 dp, xhdpi).
Usage: measure-settings49.py settings-home-unfolded.png Settings49Home.jpg
The Android test host draws its own 64 dp title above AgentAppRoot. Coordinates
are relative to the application's surface. Never register against a moving row.
"""
import argparse
import itertools
from PIL import Image

KEYS = 'Models Conversation Tools PhoneTasks Computer Assistant Permissions General About'.split()


def bounds(path, app_top):
    image = Image.open(path).convert('RGB')
    if image.size != (1600, 1800):
        raise ValueError('Expected xhdpi unfolded screen, got %s' % (image.size,))
    p = image.load()
    def ink(x, y):
        return max(p[x, y]) < 138

    hits = [y for y in range(app_top + 95, app_top + 1180)
            if sum(ink(x, y) for x in range(43, 92)) >= 2]
    bands = [[y for _, y in group] for _, group in
             itertools.groupby(enumerate(hits), lambda q: q[1] - q[0])]
    bands = [band for band in bands if len(band) > 7]
    if len(bands) != len(KEYS):
        raise ValueError('Expected nine visible category glyphs: %s' % path)
    rows = {}
    for key, band in zip(KEYS, bands):
        center = (band[0] + band[-1]) // 2
        for kind, x0, x1 in [('icon', 43, 92), ('title', 100, 530)]:
            points = [(x, y) for y in range(center - 38, center + 39) for x in range(x0, x1) if ink(x, y)]
            if not points:
                raise ValueError('Missing %s %s' % (key, kind))
            xx, yy = zip(*points)
            rows[key + '-' + kind] = (min(xx) / 2, (min(yy) - app_top) / 2,
                                      (max(yy) + 1 - min(yy)) / 2)
    return rows


def compare(android, harmony):
    expected, actual = bounds(android, 128), bounds(harmony, 0)
    print('element,android_x,android_y,android_height,harmony_x,harmony_y,harmony_height,dx,dy,dh')
    different = []
    for name, before in expected.items():
        after = actual[name]
        delta = tuple(b-a for a, b in zip(before, after))
        print(name, *before, *after, *delta, sep=',')
        if any(abs(v) >= 2 for v in delta):
            different.append(name)
    if different:
        raise SystemExit('At least 2 dp off: ' + ', '.join(different))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('android')
    parser.add_argument('harmony')
    args = parser.parse_args()
    compare(args.android, args.harmony)
