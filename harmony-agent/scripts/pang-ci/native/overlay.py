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
    main_dir = app / 'entry/src/main'
    for name in ('ChatProduct.ets', 'NativeBridge.ets'): shutil.copy(overlay / name, main_dir / 'ets/platform' / name)
    voice = main_dir / 'ets/platform/VoiceDevice.ets'
    voice.write_text(once(voice.read_text(), "from '../../../default/ets/platform/SpeechService'",
                          "from '../../../emulator/ets/platform/SpeechService'"))
    share = main_dir / 'ets/platform/IncomingShare.ets'
    share.write_text(once(share.read_text(), "from '../../../default/ets/platform/ShareInput'",
                          "from '../../../emulator/ets/platform/ShareInput'"))
    pdf = main_dir / 'ets/platform/PdfDevice.ets'
    pdf.write_text(once(pdf.read_text(), "from '../../../default/ets/platform/PdfService'",
                        "from '../../../emulator/ets/platform/PdfService'"))
    output = main_dir / 'ets/platform/ShareDevice.ets'
    output.write_text(once(output.read_text(), "from '../../../default/ets/platform/ShareService'",
                          "from '../../../emulator/ets/platform/ShareService'"))
    storage = main_dir / 'ets/platform/RuntimeStorage.ets'
    tasks = "await db.executeSql('CREATE TABLE IF NOT EXISTS task_events (run_id TEXT, seq INTEGER, state TEXT, phase TEXT, reason TEXT, at INTEGER, PRIMARY KEY(run_id,seq))');\n"
    storage.write_text("import { NativeBridge } from './NativeBridge';\n" + once(storage.read_text(), tasks, tasks + '    await NativeBridge.oldChats(db);\n'))
    module = main_dir / 'module.json5'
    module.write_text(once(module.read_text(), '"phone",', '"default",'))  # 公开模拟器的设备类型叫 default
    pages = main_dir / 'resources/base/profile/main_pages.json'
    listed = json.loads(pages.read_text())['src']
    extra = sorted('pages/' + p.stem for p in (main_dir / 'ets/pages').glob('*Preview.ets'))
    pages.write_text(json.dumps({'src': listed + [p for p in extra if p not in listed]}))
    ability = main_dir / 'ets/entryability/EntryAbility.ets'
    text = ability.read_text()
    text = once(text, "import { FoundationHost } from '../platform/FoundationHost';",
                "import { FoundationHost } from '../platform/FoundationHost';\nimport { NativeBridge } from '../platform/NativeBridge';")
    text = once(text, '    TrialPlatform.launched(launch);\n', '    TrialPlatform.launched(launch);\n    NativeBridge.launched(this.context, want);\n')
    text = once(text, "await stage.loadContent('pages/Index');", 'await stage.loadContent(NativeBridge.content());NativeBridge.start(stage, this.context);')
    ability.write_text(text)

if __name__ == '__main__': main(*sys.argv[1:3])
