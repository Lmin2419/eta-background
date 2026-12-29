"""Compare 411 x 896 dp appearance-30 Android and FoundationPreview captures.
The Android screenshot harness draws a 56 dp PANG bar before the app.
Measure the paint of every swatch relative to the unscrolled page, not its label.
"""
from PIL import Image
import sys

def measures(path, top):
    img = Image.open(path).convert('RGB')
    if img.size != (822,1792):
        raise ValueError("Expected xhdpi 411x896 dp")
    pixels = img.load()
    names = "caramel wallpaper blue purple pink red orange yellow green teal custom".split()
    glows = "follow coral aurora ocean forest".split()
    for n, name in enumerate(names + glows):
        if n < len(names):
            x, y, w = 120 + 120 * (n % 5), 501 + 164 * (n // 5), 50
        else:
            x, y, w = 128 + 132 * (n-len(names)), 1112, 65
        points = []
        for row in range(y-56, y+56):
            for col in range(x-w, x+w):
                rgb = pixels[col, row+top]
                if max(rgb)-min(rgb) > 45:
                    points.append((col,row))
        if not points:
            raise ValueError("Missing "+name+" in "+path)
        xx, yy = zip(*points)
        yield name, (min(xx), min(yy), max(xx)-min(xx)+1, max(yy)-min(yy)+1)

def main(ref, actual):
    expected = dict(measures(ref,112))
    failed = []
    print("choice,dx_dp,dy_dp,dwidth_dp,dheight_dp")
    for name, box in measures(actual,0):
        differences = [(a-b)/2 for a,b in zip(box,expected[name])]
        print(name,*differences,sep=",")
        if max(map(abs,differences)) > 2:
            failed.append(name)
    if failed:
        raise SystemExit("Over 2dp: "+", ".join(failed))

if __name__ == '__main__':
    main(*sys.argv[1:])
