#!/usr/bin/env python3
"""只给一次性工程副本加上原生验收所需的文件和接口。改不上就直接失败，不猜。"""
import json, shutil, sys
from pathlib import Path

def once(text, old, new):
    if text.count(old) != 1: raise SystemExit('产品代码变了，验收补丁要跟着改：' + old)
    return text.replace(old, new)

def emulator_services(main_dir):
    """公开 SDK 没有朗读、PDF、分享这几个系统服务，模拟器包换成 src/emulator 里的替身。"""
    for device, service in (('VoiceDevice', 'SpeechService'), ('IncomingShare', 'ShareInput'), ('PdfDevice', 'PdfService'), ('ShareDevice', 'ShareService')):
        file = main_dir / f'ets/platform/{device}.ets'
        file.write_text(once(file.read_text(), f"from '../../../default/ets/platform/{service}'", f"from '../../../emulator/ets/platform/{service}'"))

def main(app, overlay):
    app, overlay = Path(app), Path(overlay)
    if (app / '.git').exists(): raise SystemExit('只能改一次性副本')
    main_dir = app / 'entry/src/main'
    for name in ('ChatProduct.ets', 'NativeBridge.ets'): shutil.copy(overlay / name, main_dir / 'ets/platform' / name)
    # No replacement of the encoder or file writer. Only this scenario uses
    # an in-app target in place of the system Save As dialog.
    files = main_dir / 'ets/platform/DataFiles.ets'
    picker = 'await new picker.DocumentViewPicker(context).save({newFileNames:[name]})'
    selected = 'NativeBridge.trialArtifact?NativeBridge.artifactDestination(name):' + picker
    files.write_text("import { NativeBridge } from './NativeBridge';\n" + once(files.read_text(), picker, selected))
    # The disposable document provider handles only the two pickers and
    # resolves its own URI on open. Keep every product check and I/O mode.
    backup = main_dir / 'ets/platform/HarmonyBackup.ets'
    shutil.copy(overlay / 'TrialBackupPicker.ets', backup.parent)
    source = backup.read_text()
    for action in ('select', 'save'):
        original = f'await new picker.DocumentViewPicker(this.context).{action}(options)'
        source = once(source, original, f'NativeBridge.trialBackup?NativeBridge.trialBackup.{action}(options):' + original)
    source = once(source, 'fs.open(uri,mode|fs.OpenMode.NOFOLLOW)',
                  'fs.open(NativeBridge.trialBackup?NativeBridge.trialBackup.resolve(uri):uri,mode|fs.OpenMode.NOFOLLOW)')
    backup.write_text("import { NativeBridge } from './NativeBridge';\n" + source)
    emulator_services(main_dir)
    storage = main_dir / 'ets/platform/RuntimeStorage.ets'
    tasks = "await db.executeSql('CREATE TABLE IF NOT EXISTS task_events (run_id TEXT, seq INTEGER, state TEXT, phase TEXT, reason TEXT, at INTEGER, PRIMARY KEY(run_id,seq))');\n"
    text = once(storage.read_text(), tasks, tasks + '    await NativeBridge.oldChats(db);\n')
    # Only the disposable native app can fail this one write. Leave the real
    # controller, error handling, retry and SQLite persistence path in place.
    save = '      await store.save(before,after,'
    text = once(text, save, """      if (NativeBridge.rejectFirstDelete && after.conversations.some(chat =>
        chat.turns.some(turn => turn.request === 'keep80' && turn.deletedAssistant === true))) {
        NativeBridge.rejectFirstDelete = false;
        throw new Error('Native test storage unavailable');
      }
""" + save)
    storage.write_text("import { NativeBridge } from './NativeBridge';\n" + text)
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

if __name__ == '__main__':
    if sys.argv[1] == '--services': emulator_services(Path(sys.argv[2]) / 'entry/src/main')
    else: main(*sys.argv[1:3])
