"""Usage in the SDK environment with REVIEW_FONT_LIBRARY set for font200:
python3 scripts/ui-preview/check-task-modes53.py BUILD light REPORT
"""
# Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
# SprintLayoutTest.kt @ 263f2bc56. Supplemental chart of the already registered
# task53-segments-device controls on a fresh Previewer home in five modes.
import asyncio, json, os, sys
from pathlib import Path
from uitest import run

def capture(mode):
    width,height={'unfolded':(780,836),'cover':(300,714)}.get(mode,(411,840))
    density=300 if mode=='cover' else 320
    name='k10-Tasks-'+mode
    screen={'width':2*width,'height':2*height,'density':density,'color':'dark' if mode=='dark' else 'light'}
    data=json.loads(Path('tests/device/tasks/task53-segments.json').read_text(encoding='utf8'))
    steps=[{'waitFor':{'id':'pang-hub-tab-tasks'},'timeout':20},
           {'tap':{'id':'pang-hub-tab-tasks'},'settle':1},
           {'waitFor':{'id':'saved-create'},'timeout':20},
           {'expect':{'text':'还没有常用任务'}},
           {'expect':{'text':'进行中'}},{'expect':{'text':'常用'}},{'expect':{'text':'已完成'}},
           {'screenshot':name,'painted':[{'id':'saved-create'},{'text':'常用'}]}]
    actions=data['steps']
    swipe=next(i for i,s in enumerate(actions) if 'swipe' in s)
    reboot=next(i for i,s in enumerate(actions) if 'restart' in s)
    return dict(name=name,page='pages/FoundationPreview',screen=screen,steps=steps+actions[swipe:reboot]+[{'screenshot':name+'-again','painted':[{'id':'saved-create'},{'text':'常用'}]}])

if __name__=='__main__':
    build,mode,folder=sys.argv[1:4]
    if mode not in ('light','dark','cover','font200','unfolded'):
        raise ValueError(mode)
    spec=capture(mode)
    root=Path(folder)
    root.mkdir(parents=True,exist_ok=True)
    config=root/(spec['name']+'.json')
    config.write_text(json.dumps(spec,ensure_ascii=False,indent=2),encoding='utf8')
    if mode=='font200':
        font=Path(os.environ['REVIEW_FONT_LIBRARY']).resolve(strict=True)
        os.environ['PREVIEWER_SHIM']=str(font)+':'+os.environ['PREVIEWER_SHIM']
        os.environ['PREVIEW_FONT_200']='1'
    if not asyncio.run(run(build,config,root)):sys.exit(1)
