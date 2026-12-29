"""DeviceModeScreensTest.sharedSkillImport vs PangSkillsGallery49 at xhdpi."""
from pathlib import Path
from PIL import Image
import sys

def controls(path, reference, mode):
    screen=Image.open(path).convert('L')
    assert screen.size==(822,1792),path
    top=112 if reference else 0
    mask=screen.point(lambda n:255 if (n>135 if mode=='dark' else n<155) else 0)
    def read(label,left,right,middle,half,center=False):
        a,b,c,d=mask.crop((left,top+middle-half,right,top+middle+half)).getbbox()
        return label,(left+((a+c)/2 if center else a),middle-half+(b+d)/2,d-b)
    large=mode=='font200'
    yield read('back',0,120,52,43,True)
    yield read('heading',10,340,162 if large else 150,46)
    yield read('install',18,400,271 if large else 229,32)
    yield read('file',140,773,383 if large else 305,35 if large else 22)
    yield read('file-icon',52,125,455 if large else 325,44,True)
    yield read('instructions',140,778,467 if large else 353,34 if large else 20)
    if large:
        yield read('wrapped instructions',140,778,538,33)
    yield read('link',140,778,658 if large else 441,42)
    yield read('link-icon',50,125,656 if large else 440,42,True)
    yield read('installed',20,450,798 if large else 548,41)
    cy=950 if large else 647
    yield read('skill',45,550,910 if large else 624,38 if large else 23)
    yield read('description',45,550,997 if large else 676,37 if large else 22)
    yield read('more',562,648,cy,40,True)
    yield read('switch',650,780,cy,47,True)

if __name__=='__main__':
    eta,pang=map(Path,sys.argv[1:])
    failed=0
    for mode in ('light','dark','font200'):
        ref=dict(controls(eta/f'skills-transfer-{mode}.png',True,mode))
        shot=dict(controls(pang/f'tools49-skill-{mode}/Skills.jpg',False,mode))
        for name,expected in ref.items():
            delta=[(b-a)/2 for a,b in zip(expected,shot[name])]
            mismatch=max(map(abs,delta))>=2
            print('FAIL' if mismatch else 'pass',mode,name,'dx dy dh (dp)',*delta)
            failed+=mismatch
    raise SystemExit(int(failed>0))
