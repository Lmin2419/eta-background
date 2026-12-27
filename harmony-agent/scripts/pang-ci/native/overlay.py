#!/usr/bin/env python3
"""给一次性工程副本加上验收用的两个文件和三处小改动。改不上就直接失败，不猜。"""
import json, shutil, sys
from pathlib import Path

def once(text, old, new):
    if text.count(old) != 1: raise SystemExit('产品代码变了，验收补丁要跟着改：' + old)
    return text.replace(old, new)

def main(app, overlay):
    app, overlay = Path(app), Path(overlay)
    if (app / '.git').exists(): raise SystemExit('只能改一次性副本')
    main_dir, emulator = app / 'entry/src/main', app / 'entry/src/emulator/ets/platform'
    (emulator / 'SyntheticChatFixture.ts').unlink(missing_ok=True)
    for name in ('ChatProduct.ets', 'NativeBridge.ets'): shutil.copy(overlay / name, emulator / name)
    module = main_dir / 'module.json5'
    module.write_text(once(module.read_text(), '"phone",', '"default",'))  # 公开模拟器的设备类型叫 default
    pages = main_dir / 'resources/base/profile/main_pages.json'
    listed = json.loads(pages.read_text())['src']
    extra = sorted('pages/' + p.stem for p in (main_dir / 'ets/pages').glob('*Preview.ets'))
    pages.write_text(json.dumps({'src': listed + [p for p in extra if p not in listed]}))
    ability = main_dir / 'ets/entryability/EntryAbility.ets'
    text = ability.read_text()
    text = once(text, "import { FoundationHost } from '../platform/FoundationHost';",
                "import { FoundationHost } from '../platform/FoundationHost';\nimport { NativeBridge } from '../../../emulator/ets/platform/NativeBridge';")
    text = once(text, '    TrialPlatform.launched(launch);\n', '    TrialPlatform.launched(launch);\n    NativeBridge.launched(this.context, want);\n')
    text = once(text, "await stage.loadContent('pages/Index');", 'await stage.loadContent(NativeBridge.content());NativeBridge.start(stage, this.context);')
    ability.write_text(text)

if __name__ == '__main__': main(*sys.argv[1:3])
