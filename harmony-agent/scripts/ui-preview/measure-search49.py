"""SettingsSearchTest vs PangSearchGallery49. Both at xhdpi, 411x896dp.

Pass Android screenshot folder and Harmony preview output folder. Android
reserves 56dp for the host. Compare only their common visible viewport.
"""
from pathlib import Path
import sys
from PIL import Image

def measure(path, android, mode):
    image = Image.open(path).convert('L')
    assert image.size == (822,1792), (path,image.size)
    inset = 112 if android else 0
    mask = image.point(lambda value: 255 if (value > 135 if mode=='dark' else value < 155) else 0)
    def control(name,x,y,w,h,center=False):
        rect = mask.crop((x,y+inset,x+w,min(y+h,1680)+inset)).getbbox()
        if not rect:
            raise ValueError(f'{name} not found in {path}')
        left,top,right,bottom=rect
        return name, (x+((left+right)/2 if center else left),y+(top+bottom)/2,bottom-top)
    large=mode=='large'
    yield control('back',0,0,110,102,True)
    yield control('toolbar',210,0,390,102,True)
    yield control('search',0,128,106,118)
    # Bound both query glyphs and exclude the blinking insertion caret.
    yield control('query',108,128,113 if large else 68,118)
    if mode!='light':
        yield control('cancel',655 if large else 686,128,167 if large else 132,118,True)
    yield control('clear',550 if large else (596 if mode=='dark' else 712),140,48,80,True)
    centers=[327,435,561,687,810,931,1039,1163,1270,1396,1485] if large else [
        276,348,444,540,636,730,802,896,968,1062,1116]
    names=['chats','chat1','chat2','chat3','chat4','tasks','task','skills','skill','settings','category']
    for name,cy in zip(names,centers):
        radius=38 if large else 24
        yield control(name,15,cy-radius,690,radius*2)
    if large:
        yield control('haptics',131,1550,500,83)
        yield control('icon-visible',40,1570,90,110)
        yield control('switch-visible',630,1570,190,110)
    else:
        yield control('haptics',131,1162,500,52)
        yield control('summary',131,1214,500,54)
        yield control('icon',40,1142,90,120)
        yield control('switch',624,1142,180,120)

def main():
    android,preview=map(Path,sys.argv[1:])
    failures=0
    for mode in ('light','dark','large'):
        original=dict(measure(android/f'global-search-{mode}.png',True,mode))
        current=dict(measure(preview/f'shell49-search-{mode}'/'GlobalSearch.jpg',False,mode))
        for name,reference in original.items():
            delta=[(b-a)/2 for a,b in zip(reference,current[name])]
            mismatch=max(map(abs,delta))>=2
            failures+=int(mismatch)
            print('FAIL' if mismatch else 'pass',mode,name,'dx dy dh (dp)',*delta)
    return int(failures>0)

if __name__=='__main__':
    raise SystemExit(main())
