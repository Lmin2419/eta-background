"""Compare SettingsCategoryScreensTest.homeUnfolded detail text (800x900 dp, xhdpi).
Use screen coordinates after removing the Android test host's 64dp toolbar.
"""
from PIL import Image
import sys

def rows(path, top):
    image = Image.open(path).convert('RGB')
    if image.size != (1600,1800):
        raise ValueError("Expected unfolded screen")
    pixels = image.load()
    def box(x0,x1,y,height=34):
        points = [(x,i) for x in range(x0,x1) for i in range(y-height,y+height)
                  if min(pixels[x,i+top]) < 146]
        if not points:
            raise ValueError('No text around y=%d in %s'%(y,path))
        xx,yy=zip(*points)
        return min(xx), min(yy), max(yy)-min(yy)+1
    yield 'search',box(723,970,156)
    yield 'permissions-count',box(650,1100,278)
    yield 'model',box(650,1080,392,24)
    for i, key in enumerate(['models','conversation','tools','phone','computer','assistant','permissions','general','about']):
        y=509+i*112+(32 if i>=3 else 0)+(32 if i>=7 else 0)
        yield key+'-title',box(755,1160,y)
        yield key+'-value',box(1230,1550,y+4)

if __name__=='__main__':
    expected=dict(rows(sys.argv[1],128))
    failed=[]
    print('control,dx_dp,dy_dp,dheight_dp')
    for key,box in rows(sys.argv[2],0):
        diff=[(a-b)/2 for a,b in zip(box,expected[key])]
        print(key,*diff,sep=',')
        if max(map(abs,diff))>2:
            failed.append(key)
    if failed:
        raise SystemExit('Over 2dp: '+', '.join(failed))
