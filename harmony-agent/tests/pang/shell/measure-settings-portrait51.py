"""Compare SettingsCategoryScreensTest portrait snapshots, including 200% text.
Run with the Android PNG and the identically sized preview JPEG.
"""
from pathlib import Path
import argparse
from PIL import Image
import numpy as np


def rect(mask, rect, key):
    x, y, w, h = (round(v * 2) for v in rect)
    yy, xx = np.where(mask[y:y+h, x:x+w])
    if len(xx) == 0:
        raise ValueError('Missing ' + key)
    return np.array([x + xx.min(), y + yy.min(), xx.max()-xx.min()+1, yy.max()-yy.min()+1]) / 2


def bounds(path, dark, host):
    im = Image.open(path).convert('RGB')
    if im.size != (822, 1792):
        raise ValueError('Expected a 411 x 896 dp portrait xhdpi screenshot')
    # The black PANG bar belongs to the Android gallery activity.
    a = np.array(im, dtype=int)[112 if host else 0:]
    lum = (a[:, :, 0]*3 + a[:, :, 1]*6 + a[:, :, 2]) // 10
    ink = lum > 130 if dark else lum < 150
    # JPEG chroma subsampling extends blue onto background pixels.
    # Require visible foreground luma in addition to blue for both images.
    active = (a[:, :, 2] - a[:, :, 0] > 60) & (lum > 100 if dark else lum < 200)
    base = np.median(lum[14:24, 280:620])
    surfaces = np.abs(np.median(lum[:, 74:745], axis=1) - base) > 6
    rows = np.flatnonzero(surfaces)
    groups = [b for b in np.split(rows, np.where(np.diff(rows) > 3)[0]+1) if len(b) > 20]
    for i, name in enumerate(['search', 'models-card', 'phone-card'] + (['about-card'] if dark else [])):
        band = groups[i]
        yield name, np.array([band[0]/2, (band[-1]+1-band[0])/2] if dark or i < 2 else [band[0]/2])
    yield 'back', rect(ink, (10,6,44,41), 'back')
    yield 'title', rect(ink, (12, 50, 162, 49 if dark else 61), 'title')
    yield 'search-prompt', rect(ink, (56,103 if dark else 114,155,41 if dark else 57), 'search-prompt')
    yield 'permissions', rect(active, (10,161 if dark else 186,348,46 if dark else 55), 'permissions')
    yield 'model-caption', rect(ink, (11,209 if dark else 250,171,22 if dark else 37), 'model-caption')
    yield 'model-value', rect(ink, (11,231 if dark else 288,210,26 if dark else 42), 'model-value')
    y = [299,355,411,483,539,595,651,723,779] if dark else [372,460,556,668,764]
    for name, center in zip(['models','chat','tools','phone','computer','assistant','permissions','general','about'], y):
        yield name+'-title',rect(ink,(73,center-18,171,36),name)
        if not dark:
            yield name+'-value',rect(ink,(73,center+20,220,35),name+'-value')
        else:
            yield name+'-value',rect(active if name=='permissions' else ink,(247,center-17,136,34),name+'-value')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('android', type=Path)
    parser.add_argument('harmony', type=Path)
    parser.add_argument('--dark',action='store_true')
    args = parser.parse_args()
    target = dict(bounds(args.android,args.dark,True))
    result = dict(bounds(args.harmony,args.dark,False))
    failed = False
    for name, ref in target.items():
        delta = result[name] - ref
        print(name, ref, result[name], 'delta', delta)
        failed |= bool(np.max(np.abs(delta)) >= 2)
    raise SystemExit(int(failed))
