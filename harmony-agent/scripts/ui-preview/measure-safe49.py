"""Compare DeviceModeScreensTest.safeMode with the Harmony native safe mode.
Pass the Android gallery directory followed by the Harmony scenario root.
Both use 411 x 896 dp at 2 px/dp. Exclude Android's 56 dp test host.
"""
from pathlib import Path
import sys
from PIL import Image


def bounds(path, mode, android):
    im=Image.open(path).convert('L')
    assert im.size==(822,1792),path
    if android:
        im=im.crop((0,112,822,1792))
    ink=im.point(lambda c:255 if (c>129 if mode=='dark' else c<155) else 0)
    large=mode=='large'
    def region(name,left,top,right,bottom):
        box=ink.crop((left,top,right,bottom)).getbbox()
        if not box:
            raise ValueError(f'{path} does not show {name}')
        x,y,_,end=box
        return name,(left+x,top+(y+end)/2,end-y)
    yield region('back',0,0,130,100)
    yield region('title',0,104,710,215)
    for i in range(4 if large else 3):
        baseline=301+i*89 if large else 259+i*52
        radius=38 if large else 23
        yield region(f'summary {i+1}',57,baseline-radius,765,baseline+radius)
    for i in range(6 if large else 4):
        baseline=675+i*72 if large else 435+i*40
        radius=34 if large else 19
        yield region(f'paused {i+1}',57,baseline-radius,765,baseline+radius)
    if large:
        yield region('continue',40,1075,510,1236)
        yield region('diagnostics',42,1242,675,1382)
    else:
        yield region('continue',62,583,274,709)
        yield region('diagnostics',285,583,536,709)
    for i in range(3 if large else 2):
        baseline=1479+i*69 if large else 788+i*36
        radius=33 if large else 17
        yield region(f'privacy {i+1}',38,baseline-radius,789,baseline+radius)


def main(android, harmony):
    errors=[]
    for name in ('light','dark','large'):
        ref=android/f"safe-mode-{'font200' if name=='large' else name}.png"
        native=harmony/f'shell49-safe-{name}'/'SafeMode.jpg'
        expected=dict(bounds(ref,name,True))
        actual=dict(bounds(native,name,False))
        assert expected.keys()==actual.keys()
        peak=0
        for control,row in expected.items():
            diffs=tuple((b-a)/2 for a,b in zip(row,actual[control]))
            maximum=max(map(abs,diffs))
            peak=max(peak,maximum)
            if maximum>=2:
                errors.append((name,control,diffs))
        print(name,len(actual),'measurements, largest difference',peak,'dp')
    for item in errors:
        print('position or height outside 2dp',item)
    return int(bool(errors))


if __name__=='__main__':
    raise SystemExit(main(Path(sys.argv[1]),Path(sys.argv[2])))
