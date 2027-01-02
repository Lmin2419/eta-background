"""Supplemental ReferencePanelTest.kt @ 263f2bc56 captures, separate from the registered homepage journeys.
Usage in the regular SDK Previewer environment with REVIEW_FONT_LIBRARY set:
  python3 scripts/ui-preview/check-reference53.py BUILD 360-light-2 REPORT
"""
# Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import asyncio
import json
import os
from pathlib import Path
import sys
from uitest import run

HEIGHTS = {360:800,411:890,840:1024}

def scene(width, color, scale):
    if color not in ('light','dark') or width not in HEIGHTS or scale not in (1,2):
        raise ValueError('expected WIDTH-light|dark-1|2')
    shot=f'42-ref-{width}-{color}-{scale}'
    overflow=width==360 and scale==2
    hint={'id':'chat-reference-scroll-hint'}
    first={'id':'chat-reference-file'}
    steps=[
        {'waitFor':{'id':'gallery-references','enabled':True},'timeout':20},
        {'tap':{'id':'gallery-references'}},
        {'waitFor':{'id':'chat-reference-panel'}},
        {'waitFor':{**first,'a11y':'引用，文件，春季露营清单.xlsx'}},
        {'expect':{'text':'周末计划与出发时间','within':{'id':'chat-reference-conversation'}}},
        {'expect':{'text':'习惯坐靠窗的位置','within':{'id':'chat-reference-memory'}}},
        {'screenshot':shot,'painted':[first,{'id':'chat-reference-memory'}]},
        {'expect' if overflow else 'expectMissing':hint},
        {'tap':first},
        {'waitFor':{'id':'reference-picked','text':'春季露营清单.xlsx'}}
    ]
    if overflow:
        steps.extend([
            {'swipe':{'on':hint,'direction':'up','distance':0.74}},
            {'expectMissing':hint},
            {'waitFor':{'id':'chat-reference-mcp','a11y':'引用，MCP，天气预报'}},
            {'screenshot':shot+'-end','painted':[{'id':'chat-reference-mcp'}]},
            {'tap':{'id':'chat-reference-mcp'}},
            {'waitFor':{'id':'reference-picked','text':'天气预报'}}
        ])
    return dict(name=shot,page='pages/PangConversationGallery49',
                screen=dict(width=width*2,height=HEIGHTS[width]*2,density=320,color=color),steps=steps)

def bounds(tree,width,scale):
    nodes={}
    def walk(node):
        attrs=node.get('$attrs',{})
        key=attrs.get('id')
        if key and key.startswith('chat-reference-'):
            nodes[key]=[float(n)/2 for n in node['$rect'].split(',')]
            if key=='chat-reference-scroll-hint':
                if node.get('$type')!='List' or attrs.get('scrollable') is not True or attrs.get('enableScrollInteraction') is not True:
                    raise AssertionError('overflow hint must be attached to the interactive list')
                if attrs.get('focusable') is not False or attrs.get('scrollBar')!='BarState.On':
                    raise AssertionError('scroll indicator must not add a separate focus target')
        for child in node.get('$children',[]):walk(child)
    walk(tree)
    left,top,w,h=nodes['chat-reference-panel']
    if abs(left-16)>=2 or abs(w-width+32)>=2 or abs(top+h/2-HEIGHTS[width]/2+3)>=2:
        raise AssertionError('panel inset, width or vertical centre differs by at least 2dp: '+str(nodes))
    # Stage 3, 263f2bc56 run 52472253730. Both screenshots are at 2 pixels per dp.
    # The original width, touch area and overflow checks also apply after scrolling.
    large=scale==2
    expected_height=(248 if width==360 else 258) if large else 246
    if abs(h-expected_height)>=2 or abs(nodes['chat-reference-close'][3]-48)>=2:
        raise AssertionError('panel or close height differs by at least 2dp: '+str(nodes))
    for kind in ('file','conversation','memory'):
        x,y,size,height=nodes['chat-reference-'+kind]
        if abs(x-left-6)>=2 or abs(size-w+12)>=2 or height<48:
            raise AssertionError('row inset, width or hit height: '+str(nodes))
        expected_row=94 if large and width==360 and kind=='conversation' else (51 if large else 48)
        if abs(height-expected_row)>=2:
            raise AssertionError('reference row height differs by at least 2dp: '+str(nodes))
    if 'chat-reference-list' in nodes:
        _,y,_,height=nodes['chat-reference-list']
        _,last,_,row=nodes['chat-reference-mcp']
        if last<y or last+row>y+height:
            raise AssertionError('MCP row must be fully visible at the end of the list')
    return nodes

if __name__=='__main__':
    build,mode,folder=sys.argv[1:]
    width,color,scale=mode.split('-')
    spec=scene(int(width),color,int(scale))
    root=Path(folder)
    root.mkdir(parents=True,exist_ok=True)
    name=spec['name']
    config=root/(name+'.json')
    config.write_text(json.dumps(spec,ensure_ascii=False,indent=2),encoding='utf-8')
    if scale=='2':
        font=Path(os.environ['REVIEW_FONT_LIBRARY']).resolve(strict=True)
        os.environ['PREVIEWER_SHIM']=str(font)+':'+os.environ['PREVIEWER_SHIM']
        os.environ['PREVIEW_FONT_200']='1'
    if not asyncio.run(run(build,config,root)):sys.exit(1)
    result=bounds(json.loads((root/name/(name+'-tree.json')).read_text()),int(width),int(scale))
    if int(width)==360 and scale=='2':
        end=bounds(json.loads((root/name/(name+'-end-tree.json')).read_text()),int(width),int(scale))
        if 'chat-reference-list' not in end:
            raise AssertionError('scroll indicator still present after reaching the final item')
    print(name,json.dumps(result,ensure_ascii=False))
