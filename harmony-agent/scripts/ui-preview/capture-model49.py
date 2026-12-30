"""Supplemental 1:1 Android provider samples via the same Previewer as UI tests.
Run under the normal Previewer environment with BUILD MODE REPORT.
Modes: light, dark, cover, unfolded, font200, new, presets, catalog, catalog-cover-font200.
"""
import asyncio
import json
import os
from pathlib import Path
import sys

from uitest import Preview, run


def scene(mode):
    sizes={'cover':(600,1428),'unfolded':(1560,1672),'catalog-cover-font200':(600,1428)}
    width,height=sizes.get(mode,(822,1680))
    page='pages/PangModelGallery49'
    dark=mode=='dark'
    steps=[]
    if mode=='catalog':
        page='pages/PangModelCatalogPreview'
        steps=[dict(waitFor=dict(text='302.AI'),timeout=20),dict(tap=dict(text='302.AI'),settle=4),
               dict(waitFor=dict(id='catalog41-protocol-row'),timeout=20),
               dict(screenshot='page-CommunityCatalogProvider')]
    elif mode=='catalog-cover-font200':
        # With both large type and a narrow cover the first provider sits below the status card.
        page='pages/PangModelCatalogPreview'
        steps=[dict(waitFor=dict(text='内置目录快照'),timeout=20),
               dict(swipe=dict(direction='up',distance=.34,duration=.62),settle=2.2),
               dict(waitFor=dict(text='302.AI'),timeout=20),
               dict(tap=dict(text='302.AI'),settle=2),
               dict(waitFor=dict(text='提供商'),timeout=20),
               dict(swipe=dict(direction='up',distance=.18,duration=.62),settle=2.2),
               dict(waitFor=dict(id='catalog-model-query'),timeout=18),
               dict(waitFor=dict(id='catalog-select-visible',enabled=True),timeout=15),
               dict(waitFor=dict(id='catalog-clear-selection',enabled=False),timeout=15),
               dict(dump='catalog-provider'),
               dict(tap=dict(id='catalog-select-visible'),settle=1.4),
               dict(waitFor=dict(text='已选 113 / 113 个模型'),timeout=15),
               dict(waitFor=dict(id='catalog-import',enabled=True),timeout=15),
               dict(waitFor=dict(id='catalog-clear-selection',enabled=True),timeout=15),
               dict(dump='catalog-selected'),
               dict(tap=dict(id='catalog-clear-selection'),settle=1.4),
               dict(waitFor=dict(text='已选 0 / 113 个模型'),timeout=15),
               dict(waitFor=dict(id='catalog-import',enabled=False),timeout=15),
               dict(dump='catalog-cleared')]
    elif mode=='presets':
        steps=[dict(waitFor=dict(id='model-gallery-presets',enabled=True),timeout=20),
               dict(tap=dict(id='model-gallery-presets'),settle=4),
               dict(waitFor=dict(text='深度'),timeout=20),dict(screenshot='model-presets-light')]
    else:
        steps=[dict(waitFor=dict(id='model-gallery-providers',enabled=True),timeout=20)]
        if dark: steps.append(dict(tap=dict(id='model-gallery-theme'),settle=0.5))
        steps += [dict(tap=dict(id='model-gallery-providers'),settle=5),
                  dict(waitFor=dict(id='provider-row-builtin-openai'),timeout=20)]
        if mode=='new':
            steps += [dict(tap=dict(id='provider-add-custom'),settle=4),dict(screenshot='page-ModelProviderNew')]
        else:
            steps += [dict(screenshot='k10-ModelProviders-'+mode),
                      dict(tap=dict(id='provider-row-builtin-openai'),settle=5),
                      dict(waitFor=dict(id='provider-config-tab'),timeout=20),
                      dict(screenshot='k10-ModelProviderDetail-'+mode)]
            if mode=='font200':
                # Keep the Android comparison shot above unchanged. The new
                # protocol is an unsaved draft, not yet the active service.
                value=dict(id='provider-protocol-value',text='OpenAI Chat Completions')
                hint=dict(id='provider-protocol-summary',text='传统兼容协议')
                steps += [dict(waitFor=dict(id='provider-protocol-value',text='OpenAI Responses'),timeout=20),
                          dict(waitFor=dict(id='provider-protocol-summary',text='主流标准协议'),timeout=20),
                          dict(tap=dict(id='provider-protocol'),settle=2),
                          dict(waitFor=dict(id='provider-protocol-chat_completions'),timeout=20),
                          dict(screenshot='provider-protocol-options-font200'),
                          dict(tap=dict(id='provider-protocol-chat_completions'),settle=2),
                          dict(waitFor=value,timeout=20),dict(waitFor=hint,timeout=20),
                          dict(screenshot='provider-protocol-draft-font200'),
                          dict(back=True,settle=2),
                          dict(waitFor=dict(id='provider-row-builtin-openai'),timeout=20),
                          dict(tap=dict(id='provider-row-builtin-openai'),settle=2),
                          dict(waitFor=value,timeout=20),dict(waitFor=hint,timeout=20),
                          dict(screenshot='provider-protocol-reopened-font200')]
    return dict(name='models-'+mode,page=page,
                screen=dict(width=width,height=height,density=320,color='dark' if dark else 'light'),steps=steps)


if __name__=='__main__':
    build,mode,root=sys.argv[1:4]
    Preview.locale='en_US' if mode=='presets' else 'zh_CN'
    out=Path(root)
    out.mkdir(parents=True,exist_ok=True)
    config=out/('models-'+mode+'.json')
    config.write_text(json.dumps(scene(mode),indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
    if mode in ('font200','catalog-cover-font200'):
        library=Path(os.environ['REVIEW_FONT_LIBRARY']).resolve(strict=True)
        os.environ['PREVIEWER_SHIM']=str(library)+':'+os.environ['PREVIEWER_SHIM']
        os.environ['PREVIEW_FONT_200']='1'
    sys.exit(0 if asyncio.run(run(build,config,out)) else 1)
