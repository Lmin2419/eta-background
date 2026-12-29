"""Compare MainHubScreensTest.sidebar and shell49-sidebar-gallery (xhdpi).

Android's gallery harness takes 56dp above the sidebar. The footer aligns
to the display bottom in both captures. The hub uses more real shortcuts
than the one More entry supplied by the Android screenshot test.
"""
import sys
from PIL import Image


def controls(path, top):
    img = Image.open(path).convert("L")
    if img.size != (822, 1792):
        raise ValueError("expected 411×896dp xhdpi")
    ink = img.load()
    for key, left, right, expected, radius, center in [
            ('brand', 16, 360, 64, 47, False), ('close', 542, 666, 64, 45, True),
            ('pinned', 26, 310, 168, 32, False), ('pinned-row', 85, 565, 244, 39, False),
            ('recent', 26, 310, 340, 31, False), ('all', 477, 660, 340, 33, True),
            ('recent-1', 85, 628, 436, 37, False), ('recent-2', 85, 628, 526, 37, False),
            ('recent-3', 85, 628, 616, 37, False), ('recent-4', 85, 628, 706, 37, False),
            ('more', 26, 310, 788, 33, False), ('images', 101, 400, 862, 38, False),
            ('settings', 16, 114, 1728, 50, True), ('search', 136, 185, 1728, 47, True),
            ('placeholder', 193, 481, 1728, 48, False), ('new', 562, 663, 1728, 50, True)]:
        inset = top if expected < 1700 else 0
        points = [(x,y) for y in range(expected-radius,expected+radius)
                  for x in range(left,right) if ink[x,y+inset]<157]
        if not points:
            raise ValueError('missing '+key)
        xs,ys = zip(*points)
        yield key, ((min(xs)+max(xs))/2 if center else min(xs),
                    (min(ys)+max(ys))/2, max(ys)-min(ys)+1)


if __name__ == '__main__':
    android = dict(controls(sys.argv[1],112))
    harmony = dict(controls(sys.argv[2],0))
    failed = False
    for name, rect in android.items():
        delta = max(abs(a-b) for a,b in zip(rect,harmony[name]))/2
        print(name,rect,harmony[name],delta)
        failed |= delta>2
    sys.exit(int(failed))
