#!/usr/bin/env python3
"""给一次性工程副本加上验收用的示例服务和界面树。改不上就直接失败，不猜。"""
import base64, json, runpy, shutil, sys, tempfile
from pathlib import Path

def once(text, old, new):
    if text.count(old) != 1: raise SystemExit('产品代码变了，验收补丁要跟着改：' + old)
    return text.replace(old, new)

def emulator_services(main_dir):
    """公开 SDK 没有朗读、PDF、分享这几个系统服务，模拟器包换成 src/emulator 里的替身。"""
    for device, service in (('VoiceDevice', 'SpeechService'), ('IncomingShare', 'ShareInput'), ('PdfDevice', 'PdfService'), ('ShareDevice', 'ShareService')):
        file = main_dir / f'ets/platform/{device}.ets'
        file.write_text(once(file.read_text(), f"from '../../../default/ets/platform/{service}'", f"from '../../../emulator/ets/platform/{service}'"))

def table_samples(main_dir):
    # build.sh copies entry/src only. Use the generator beside the checked-out
    # test sources, never a path relative to the temporary app or current shell.
    generator = Path(__file__).resolve().parents[3] / 'tests/device/media/make-table-samples.py'
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp) / 'files'
        runpy.run_path(str(generator))['samples'](folder)
        lines = []
        for symbol, name in [('trialTableCsv', 'quoted.csv'), ('trialTableXlsx', 'two-sheets.xlsx')]:
            value = base64.b64encode((folder / name).read_bytes()).decode('ascii')
            lines.append(f"export const {symbol} = '{value}';")
        (main_dir / 'ets/platform/TableSamples.ts').write_text('\n'.join(lines) + '\n')

def media_outputs(main_dir, overlay):
    # Special test launches only. Ordinary launches and production keep the
    # native system clipboard, album permissions and share interface.
    shutil.copy(overlay / 'SampleOutputs.ets', main_dir / 'ets/platform')
    probe = main_dir / 'ets/ui/pang/media/SpeechSystemProbe.ets'
    source = once(probe.read_text(), 'await pasteboard.getSystemPasteboard().setData(data);',
                  'await (NativeBridge.trialClipboard||pasteboard.getSystemPasteboard()).setData(data);')
    # Exercise the existing visible fallback when the toast host is unavailable.
    toast = '      this.getUIContext().getPromptAction().showToast({'
    source = once(source, toast, "      if(NativeBridge.trialClipboard)throw Error('sample toast unavailable');\n" + toast)
    probe.write_text("import { NativeBridge } from '../../../platform/NativeBridge';\n" + source)
    gallery = main_dir / 'ets/platform/pang/media/GeneratedGallery.ets'
    source = once(gallery.read_text(), 'const library=photoAccessHelper.getPhotoAccessHelper(context);',
                  'const library=NativeBridge.trialAlbum||photoAccessHelper.getPhotoAccessHelper(context);')
    source = once(source, 'await imageOutputPort(context).share(fileUri.getUriFromPath(file.path));',
                  'await (NativeBridge.trialAlbum||imageOutputPort(context)).share(fileUri.getUriFromPath(file.path));')
    gallery.write_text("import { NativeBridge } from '../../NativeBridge';\n" + source)

def main(app, overlay):
    app, overlay = Path(app), Path(overlay)
    if (app / '.git').exists(): raise SystemExit('只能改一次性副本')
    main_dir = app / 'entry/src/main'
    for name in ('ChatProduct.ets', 'NativeBridge.ets'): shutil.copy(overlay / name, main_dir / 'ets/platform' / name)
    shutil.copy(overlay / 'SampleImages.ts', main_dir / 'ets/platform/SampleImages.ts')
    table_samples(main_dir)
    media_outputs(main_dir, overlay)
    studio = main_dir / 'ets/platform/pang/media/ImageStudioPort.ets'
    method = '  async request(wire:ImageWire):Promise<string>{\n'
    sample = '    const trial = NativeBridge.trialImages;\n    if (trial) return trial.reply(wire.url, wire.headers, wire.body);\n'
    studio.write_text("import { NativeBridge } from '../../NativeBridge';\n" + once(studio.read_text(), method, method + sample))
    # Only after the sample has actually been cancelled. Earlier malformed
    # responses must still run their normal cleanup. Restart uses real unlink.
    unlink = '  async remove(id:string):Promise<void>{\n'
    rejected = "    if (NativeBridge.trialImages?.cancelledTrial) throw Error('sample removal denied');\n"
    studio.write_text(once(studio.read_text(), unlink, unlink + rejected))
    studio.write_text(once(studio.read_text(), '  cancel():void{if(this.active)this.detach(this.active);',
                           '  cancel():void{NativeBridge.trialImages?.cancel();if(this.active)this.detach(this.active);'))
    emulator_services(main_dir)
    # This goes only into the disposable app. Leave the default no-service
    # emulator path intact for all other scenes, including restarts.
    shutil.copy(overlay / 'SampleSpeech.ets', main_dir / 'ets/platform/SampleSpeech.ets')
    voice = main_dir / 'ets/platform/VoiceDevice.ets'
    before = once(voice.read_text(), 'available:boolean=SpeechService.supported;',
                  'available:boolean=NativeBridge.trialSpeech||SpeechService.supported;')
    before = once(before, 'service:SpeechService=new SpeechService();',
                  'service:SpeechService=NativeBridge.trialSpeech?new SampleSpeech():new SpeechService();')
    voice.write_text("import { NativeBridge } from './NativeBridge';\nimport { SampleSpeech } from './SampleSpeech';\n" + before)
    storage = main_dir / 'ets/platform/RuntimeStorage.ets'
    tasks = "await db.executeSql('CREATE TABLE IF NOT EXISTS task_events (run_id TEXT, seq INTEGER, state TEXT, phase TEXT, reason TEXT, at INTEGER, PRIMARY KEY(run_id,seq))');\n"
    storage.write_text("import { NativeBridge } from './NativeBridge';\n" + once(storage.read_text(), tasks, tasks + '    await NativeBridge.oldChats(db);\n'))
    module = main_dir / 'module.json5'
    module.write_text(once(module.read_text(), '"phone",', '"default",'))  # 公开模拟器的设备类型叫 default
    # The image trial deliberately loses just the first index read. Retry
    # reaches the installed database without changing its files or keys.
    read = '  read():Promise<string>{return this.db.read(this.key);}'
    storage.write_text(once(storage.read_text(), read, """  private galleryReadAttempted:boolean=false;
  read():Promise<string>{
    if(this.key==='pang_image_studio'&&NativeBridge.trialImages&&!this.galleryReadAttempted){
      this.galleryReadAttempted=true;
      return Promise.reject(new Error('Native test gallery unavailable'));
    }
    return this.db.read(this.key);
  }"""))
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
