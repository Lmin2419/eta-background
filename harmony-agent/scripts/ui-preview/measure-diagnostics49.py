"""Compare DeviceModeScreensTest.localCrashDiagnostics at 411 x 896 dp (xhdpi)."""
from itertools import groupby
from pathlib import Path
from sys import argv
from PIL import Image


def boxes(file, inset):
    image = Image.open(file).convert("L")
    assert image.size == (822, 1792)
    def rows(x, right, start, end):
        def has_ink(y):
            return image.crop((x, y + inset, right, y + inset + 1)).getextrema()[0] < 140
        return [(a[0], a[-1]) for yes, group in groupby(range(start, end), key=has_ink)
                if yes and len(a := list(group)) > 2]
    titles = rows(44, 620, 95, 455)
    actions = rows(148, 690, 455, 760)
    stats = rows(64, 725, 760, 1650)
    assert [len(titles), len(actions), len(stats)] == [4, 4, 15], (titles, actions, stats)
    return titles + actions + stats


labels = ["title","count","trend","note","export","export description","engine","engine description",
          "clear","starts","median","first cold","cold time","cold steps","cold steps (wrap)","slow",
          "warm","warm time","warm frame","second cold","second time","second steps","second steps (wrap)"]
reference = boxes(Path(argv[1]), 112)  # 56 dp Android test harness action bar
actual = boxes(Path(argv[2]), 0)
errors = []
for label, (top, bottom), (y, end) in zip(labels, reference, actual, strict=True):
    center = abs(top + bottom - y - end) / 4
    height = abs(bottom - top - end + y) / 2
    if max(center, height) > 2:
        errors.append((label, center, height))
print(f"{len(labels)} labels and chart, errors over 2 dp (name, center, height): {errors}")
assert not errors
