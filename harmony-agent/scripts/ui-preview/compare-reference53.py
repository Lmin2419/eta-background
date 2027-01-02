"""Compare Stage3 42-ref captures against the SDK screenshots without rescaling.
    python3 scripts/ui-preview/compare-reference53.py ANDROID_ETA_STAGE3 PREVIEW_REPORT

The Android host omits its system bars. Compare panel edges and the centres of
visible text bands relative to the centre of each content area at 2 px/dp.
"""
# ReferencePanelTest.kt @ 263f2bc56. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
from pathlib import Path
import sys
from PIL import Image


def measure(path, width, dark):
    with Image.open(path) as source:
        if source.width != width*2:
            raise AssertionError(f'unexpected reference density in {path}')
        image=source.convert('RGBA')
    w,h=image.size
    pixels=image.load()
    ys=range(h//2-320,h//2+320)
    # The PNG outside Android's panel is transparent. ArkUI paints a thin
    # outline atop a solid same-colour page. Probe 40dp in, outside the radius.
    bg=pixels[80,ys.start][0]
    if path.suffix=='.png':
        panel=[y for y in ys if pixels[80,y][3]>125]
    else:
        panel=[y for y in ys if abs(pixels[80,y][0]-bg)>6]
    if not panel:
        raise AssertionError(f'missing panel in {path}')

    def centers(xs):
        found=[]
        first=None
        for y in ys:
            ink=any(pixels[x,y][3]>200 and (pixels[x,y][0]>134 if dark else pixels[x,y][0]<130) for x in xs)
            if ink and first is None:
                first=y
            elif not ink and first is not None:
                if y-first>3:
                    found.append((first+y-h)/4)
                first=None
        return found

    return {
        'height':[(panel[-1]+1-panel[0])/2],
        'edges':[(panel[0]-h/2)/2,(panel[-1]+1-h/2)/2],
        'titles':centers(range(61,170)),
        'labels':centers(range(w-159,w-61)),
    }


def compare(android, captures):
    failures=[]
    for width in (360,411,840):
        for theme in ('light','dark'):
            for suffix in (('1','2','2-end') if width==360 else ('1','2')):
                name=f'42-ref-{width}-{theme}-{suffix}'
                path=captures/name.removesuffix('-end')/(name+'.jpg')
                original=measure(android/(name+'.png'),width,theme=='dark')
                port=measure(path,width,theme=='dark')
                differences={}
                for kind,expected in original.items():
                    actual=port[kind]
                    if len(expected)!=len(actual):
                        failures.append((name,kind,expected,actual))
                        continue
                    differences[kind]=max(abs(a-b) for a,b in zip(expected,actual))
                    if differences[kind]>=2:
                        failures.append((name,kind,expected,actual))
                print(name,original['height'][0],port['height'][0],differences)
    if failures:
        raise AssertionError('mismatched text bands or positions differ by at least 2dp: '+repr(failures))


if __name__=='__main__':
    compare(Path(sys.argv[1]),Path(sys.argv[2]))
