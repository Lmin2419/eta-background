"""Supplemental Android DeviceModeScreens conversation captures. Run under the normal Previewer environment.

python3 scripts/ui-preview/capture-conversation49.py BUILD MODE REPORT
Modes are light, dark, font200, wide, process, queued, selection, selection-dark and recheck.
Android's synthetic title bar is 56dp on phones or 64dp on wide. Use only the app viewport.
"""
import asyncio
import json
import os
from pathlib import Path
import sys

from uitest import Preview, run


def scene(mode):
    dark=mode in ('dark','selection-dark')
    page='chat' if mode in ('light','dark','font200','wide') else mode.split('-')[0]
    width,height=(1800,1272) if mode=='wide' else (822,1680)
    name={'light':'home-chat-light','dark':'home-chat-dark','font200':'home-chat-font200',
          'wide':'wide-home-chat','queued':'home-queued-light','process':'home-fold-light',
          'selection':'home-multiselect-light','selection-dark':'home-multiselect-dark',
          'recheck':'home-recheck-light'}[mode]
    steps=[dict(waitFor=dict(id='gallery-'+page,enabled=True),timeout=20)]
    if dark:
        steps += [dict(tap=dict(id='gallery-theme'),settle=0.4)]
    steps += [dict(tap=dict(id='gallery-'+page),settle=2),
              dict(waitFor=dict(id='eta-chat-message-list'),timeout=22),
              dict(screenshot=name)]
    if mode in ('light','dark','font200'):
        steps += [dict(tap=dict(id='pang-chat-title-model'),settle=1.5),
                  dict(waitFor=dict(text='Small Model'),timeout=18),dict(screenshot='panel-model-'+mode)]
    if mode=='process':
        steps += [dict(tap=dict(id='pang-work-process-header'),settle=1),
                  dict(screenshot='home-fold-expanded-light')]
    return dict(name='conversation-'+mode,page='pages/PangConversationGallery49',
        screen=dict(width=width,height=height,density=320,color='dark' if dark else 'light'),steps=steps)


if __name__=='__main__':
    build,mode,out=sys.argv[1:4]
    Preview.locale='en_US'
    out=Path(out)
    out.mkdir(parents=True,exist_ok=True)
    config=out/('capture-'+mode+'.json')
    config.write_text(json.dumps(scene(mode),indent=2),encoding='utf-8')
    if mode=='font200':
        library=Path(os.environ['REVIEW_FONT_LIBRARY']).resolve(strict=True)
        os.environ['PREVIEWER_SHIM']=str(library)+':'+os.environ['PREVIEWER_SHIM']
        os.environ['PREVIEW_FONT_200']='1'
    sys.exit(0 if asyncio.run(run(build,config,out)) else 1)
