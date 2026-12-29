"""Compare MainHubScreensTest.hub-chat-light and shell49-home-gallery."""
from PIL import Image
import sys


def bounds(path, header):
    frame=Image.open(path).convert('RGB')
    if frame.size != (822,1792):
        raise ValueError('expected 411×896dp xhdpi')
    ink=frame.convert('L').load()
    # Android capture adds a 56dp title. Top controls are top anchored,
    # composer is centered in the remaining area, footer bottom anchored.
    for name, left, right, y, size in [
            ('menu',25,106,56,42),('search',710,810,56,42),
            ('footprints',290,550,703,65),('greeting',180,640,823,52),
            ('prompt',50,770,958,47),('add',45,136,1053,49),
            ('model',140,592,1053,49),('mic',680,773,1053,49),
            ('chat',76,164,1728,47),('projects',261,354,1728,47),
            ('desktop',455,550,1728,47),('tasks',655,756,1728,47)]:
        dy = header if y<150 else header//2 if y<1550 else 0
        pts=[(x,j) for j in range(y-size,y+size) for x in range(left,right) if ink[x,j+dy]<169]
        if not pts: raise ValueError('missing '+name)
        xs,ys=zip(*pts)
        yield name,(min(xs) if name in ('prompt','model') else (min(xs)+max(xs))/2,
                    (min(ys)+max(ys))/2,max(ys)-min(ys)+1)
    for key,left in [('desktop-count',498),('tasks-count',682)]:
        pts=[(x,y) for x in range(left,left+92) for y in range(1668,1745)
             if frame.getpixel((x,y))[0]-frame.getpixel((x,y))[1]>60]
        xs,ys=zip(*pts)
        yield key,((min(xs)+max(xs))/2,(min(ys)+max(ys))/2,max(ys)-min(ys)+1)


if __name__=='__main__':
    android=dict(bounds(sys.argv[1],112))
    harmony=dict(bounds(sys.argv[2],0))
    failed=False
    for name,rect in android.items():
        delta=max(abs(a-b) for a,b in zip(rect,harmony[name]))/2
        print(name,rect,harmony[name],delta)
        failed |= delta>2
    sys.exit(int(failed))
