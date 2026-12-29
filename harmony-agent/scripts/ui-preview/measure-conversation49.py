"""Measure Android DeviceModeScreens vs native gallery at 411x840dp.
Usage: python3 scripts/ui-preview/measure-conversation49.py home-chat-light.png home-chat-light.jpg
The Android synthetic title bar is excluded. The extra direct Delete action on
Harmony has its own older regression coverage and follows the three shared actions.
"""
import sys
from PIL import Image


def read_points(path):
    frame=Image.open(path).convert('L')
    if frame.size not in ((822,1792),(822,1680)):
        raise ValueError('expected DeviceMode phone chat at 320dpi')
    y0=frame.height-1680
    data=frame.load()
    dark=data[0,y0+112]<134
    def region(name, left, top, right, bottom, center=True):
        pts=[(x,y) for x in range(left*2,right*2) for y in range(top*2,bottom*2)
             if (data[x,y+y0]>120 if dark else data[x,y+y0]<152)]
        if not pts:raise ValueError('missing '+name)
        xs,ys=zip(*pts)
        bounds=((min(xs)+max(xs))/4,(min(ys)+max(ys))/4,(max(ys)-min(ys)+1)/2)
        return name,bounds if center else (min(xs)/2,max(xs)/2,bounds[1],bounds[2])

    yield region('history',8,4,60,52)
    yield region('title',72,5,335,31)
    yield region('model',72,33,335,55)
    yield region('more',351,4,403,52)
    for i,y in enumerate((125,151,200,239,265,296,322,353,379,440,489,515,541)):
        yield region('line-'+str(i+1),12,y-12,395,y+12,False)
    for name,x in [('copy',29),('retry',69),('actions',109)]:
        yield region(name,x-19,561,x+19,594)
    yield region('attach',18,779,62,822)
    yield region('draft',64,779,335,822,False)
    yield region('mic',349,779,394,822)


if __name__=='__main__':
    android=dict(read_points(sys.argv[1]))
    harmony=dict(read_points(sys.argv[2]))
    failed=False
    for name,rect in android.items():
        delta=max(abs(a-b) for a,b in zip(rect,harmony[name]))
        print(name,rect,harmony[name],delta)
        failed |= delta>2
    sys.exit(int(failed))
