"""Compare ActionSafetyScreenTest.usageScreenshots, English chart, 411×896dp xhdpi."""
import sys
from PIL import Image


def controls(path, top):
    image = Image.open(path).convert("L")
    if image.size != (822, 1792):
        raise ValueError("expected 411×896dp xhdpi")
    ink = image.load()

    def label(name, left, right, start, end, center=False):
        points = [(x, y) for y in range(start, end) for x in range(left, right)
                  if ink[x, y + top] < 166]
        if not points:
            raise ValueError(f"missing {name}")
        xs, ys = zip(*points)
        return name, ((min(xs)+max(xs))/2 if center else min(xs),
                      (min(ys)+max(ys))/2, max(ys)-min(ys)+1)

    yield label('back', 25, 104, 20, 96, True)
    yield label('title', 22, 400, 99, 179)
    yield label('today', 22, 400, 180, 229)
    yield label('total', 22, 680, 229, 309)
    for metric, x in [('input', 28), ('output', 286), ('cached', 544)]:
        yield label(metric, x-8, x+180, 310, 350)
        yield label(metric+'-label', x-8, x+180, 351, 398)
    yield label('runs', 22, 300, 398, 449)
    yield label('week', 50, 400, 490, 549)
    yield label('chart', 110, 375, 550, 620, True)
    yield label('table', 458, 715, 550, 620, True)
    yield label('selected', 50, 600, 626, 696)
    for n in range(7):
        x = 111 + n*100
        ys = [y for y in range(710, 960) if ink[x, y + top] < 199]
        if not ys:
            raise ValueError(f"missing bar {n}")
        xs = [k for k in range(x-45, x+46) if ink[k, max(ys)-10+top] < 199]
        yield f'bar-{n}', ((min(xs)+max(xs))/2, (min(ys)+max(ys))/2,
                           max(ys)-min(ys)+1, max(xs)-min(xs)+1)
        yield label(f'day-{n}', x-47, x+47, 962, 1015, True)
    yield label('models', 50, 540, 1040, 1108)
    for n, y in enumerate([1119,1245]):
        yield label(f'model-{n}', 49, 486, y, y+59)
        yield label(f'counts-{n}', 49, 486, y+59, y+99)
        yield label(f'amount-{n}', 540, 775, y, y+99, True)
    yield label('alert', 137, 591, 1399, 1448)
    yield label('state', 137, 591, 1448, 1490)
    yield label('hint', 51, 766, 1517, 1610)


if __name__ == '__main__':
    # The Android gallery has a separate 56dp test harness header.
    android = dict(controls(sys.argv[1], 112))
    harmony = dict(controls(sys.argv[2], 0))
    failed = False
    for name, rect in android.items():
        delta = max(abs(a-b) for a, b in zip(rect, harmony[name]))/2
        print(name, rect, harmony[name], delta)
        failed |= delta > 2
    sys.exit(int(failed))
