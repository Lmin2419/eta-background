"""Measure AssistantOverlaySettings at 320 dpi. Android has a 56 dp gallery host."""
import sys
from pathlib import Path
from PIL import Image

def controls(path, android):
    image=Image.open(path).convert('L')
    assert image.size==(822,1792),path
    if android:
        image=image.crop((0,112,822,1792))
    for name,region in [
        ('back',(0,0,120,104)),('title',(0,104,760,196)),
        ('group',(0,200,470,264)),('model',(32,273,640,329)),
        ('follow',(32,331,640,389)),('model arrow',(705,280,800,380)),
        ('effort',(32,412,550,491)),('selected',(570,412,795,491)),
        ('note 1',(40,557,570,589)),('note 2',(40,590,570,622)),('note 3',(40,623,570,656))]:
        left,top,_,_=region
        threshold=220 if name=='model arrow' else 161
        box=image.crop(region).point(lambda v:255 if v<threshold else 0).getbbox()
        if not box:
            raise ValueError(f'{path} missing {name}')
        x,y,_,bottom=box
        yield name,(left+x,top+(y+bottom)/2)

if __name__=='__main__':
    ref=dict(controls(Path(sys.argv[1])/'page-AssistantOverlaySettings.png',True))
    actual=dict(controls(Path(sys.argv[2])/'shell49-assistant-gallery'/'AssistantOverlaySettings.jpg',False))
    errors=[]
    for name,(left,center) in ref.items():
        delta=((actual[name][0]-left)/2,(actual[name][1]-center)/2)
        print(name,delta,'dp')
        errors.extend(abs(value) for value in delta)
    assert max(errors)<2,max(errors)
