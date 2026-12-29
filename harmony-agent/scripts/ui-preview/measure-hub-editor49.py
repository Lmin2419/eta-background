"""Compare the English MainHubScreensTest.barEditor at xhdpi (411×896 dp).
The HarmonyOS third slot is Computer. Terminal requires Android's Linux runtime.
"""
from sys import argv
from PIL import Image


def sample(image, name, left, top, right, bottom):
    pixels = image.crop((left,top,right,bottom)).point(lambda x: 255 if x < 146 else 0)
    bounds = pixels.getbbox()
    assert bounds, name
    return (left+bounds[0], top+bounds[1], left+bounds[2], top+bounds[3])


boxes = [('reset',35,1110,220,1186,'left'), ('title',230,1110,577,1186,'center'),
         ('done',590,1110,784,1186,'right'), ('hint',38,1200,784,1308,'center'),
         ('chat',56,1326,268,1369,'center'), ('projects',316,1326,500,1369,'center'),
         ('third slot',562,1326,753,1369,'center')]
for n,y in enumerate([1480,1588,1696],2):
    boxes += [(f'slot {n}',50,y-38,265,y+38,'left'),(f'dropdown {n}',716,y-38,770,y+38,'center')]
images = [Image.open(p).convert('L') for p in argv[1:]]
assert len(images)==2 and all(i.size==(822,1792) for i in images)
errors = []
for name,x,y,r,b,anchor in boxes:
    def point(i):
        l,t,right,end = sample(i,name,x,y,r,b)
        return (dict(left=l,center=(l+right)/2,right=right)[anchor],(t+end)/2,end-t)
    dx,dy,dh = [abs(a-b)/2 for a,b in zip(*(point(i) for i in images))]
    print(name,dx,dy,dh)
    if max(dx,dy,dh)>2:
        errors.append(name)
assert not errors, errors
