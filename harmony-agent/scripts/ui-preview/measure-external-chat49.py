"""Compare ExternalChatPreview39Test.pickerListIsReadable xhdpi controls.
Measure visible paint in absolute pixels. Include the unchecked third row,
and exclude partially visible rows beneath the scrolling viewport.
"""
import sys
from PIL import Image
import itertools


def rectangles(path):
    image = Image.open(path).convert("RGB")
    if image.size != (822, 1792):
        raise ValueError('Expected 411 x 896 dp xhdpi')
    pixel = image.load()
    # Both captures contain the top bar of the page behind the open sheet.
    # Ignore that bar, locate the heading by the center column and then
    # measure the successive lines on the left half of the page.
    def lines(x0,x1,y0,y1,minimum=5):
        hits = [y for y in range(y0,y1)
                if sum(1 for x in range(x0,x1) if max(pixel[x,y])<160)>=minimum]
        for _, group in itertools.groupby(enumerate(hits), lambda item: item[0]-item[1]):
            ys = [y for _,y in group]
            if len(ys)<10:
                continue
            xs = [x for x in range(x0,x1) if any(max(pixel[x,y])<160 for y in ys)]
            yield min(xs),ys[0],ys[-1]-ys[0]+1
    sheet_top = next(y for y in range(800) if min(pixel[200,y])>242)
    title = next(lines(178,644,sheet_top+50,sheet_top+150))
    yield 'title',title
    top = title[1]
    body = list(lines(34,700,top+65,top+1186))
    if len(body) != 16:
        raise ValueError('Expected notice, total and seven title/date pairs: '+repr(body))
    yield 'notice',body[0]
    yield 'total',body[1]
    for index in range(7):
        yield 'title-'+str(index+1),body[2+index*2]
        yield 'metadata-'+str(index+1),body[3+index*2]
    checks = list(lines(716,788,top+238,top+1170))
    if len(checks)!=6:
        raise ValueError('Expected six checked circles: '+repr(checks))
    for index, box in zip([1,2,4,5,6,7], checks):
        yield 'check-'+str(index),box
    yield 'confirm',next(lines(20,802,top+1190,min(1792,top+1360),400))


if __name__ == '__main__':
    expected = dict(rectangles(sys.argv[1]))
    failed = []
    print("control,dx_dp,dy_dp,dheight_dp")
    for name, box in rectangles(sys.argv[2]):
        deltas = [(a-b)/2 for a,b in zip(box,expected[name])]
        print(name,*deltas,sep=",")
        if max(map(abs,deltas))>2:
            failed.append(name)
    if failed:
        raise SystemExit('Over 2dp: '+', '.join(failed))
