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

def media_services(main_dir, overlay):
    platform = main_dir / 'ets/platform'
    shutil.copy(overlay / 'MediaSamples.ets', platform)
    catalog = platform / 'VoiceCatalogDevice.ets'
    start = '  if(deviceInfo.sdkApiVersion<23)'
    catalog.write_text("import { NativeBridge } from './NativeBridge';\nimport { sampleCatalogRequest } from './MediaSamples';\n"
                       + once(catalog.read_text(), start, "  if (NativeBridge.mediaSample==='voices') input=sampleCatalogRequest(input);\n" + start))
    browser = platform / 'BrowserHost.ets'
    original = '    try{result=await this.controller.runJavaScript(code);}'
    browser.write_text("import { NativeBridge } from './NativeBridge';\nimport { receiptPage } from './MediaSamples';\n"
                       + "import { BROWSER_READ_SCRIPT } from '../core/browser';\n"
                       + once(browser.read_text(), original,
                              "    if (NativeBridge.mediaSample==='receipts'&&code===BROWSER_READ_SCRIPT) code=receiptPage+code;\n" + original))

def browser_refresh_sample(main_dir):
    # Only this scene installs the resource callback. All other WebViews,
    # including receipts on about:blank, keep the original unmodified builder.
    panel = main_dir / 'ets/components/BrowserPanel.ets'
    source = panel.read_text()
    start = source.index("      Web({src:'about:blank',controller:this.host.controller})")
    end = source.index('        if(!this.committed&&!this.loading&&!this.agentUsed&&!this.focused)', start)
    web = source[start:end]
    sample = web + '        .onInterceptRequest((event)=>refreshResponse(event?.request))\n'
    panel.write_text("import { NativeBridge } from '../platform/NativeBridge';\n"
                     + "import { refreshResponse } from '../platform/MediaSamples';\n"
                     + once(source, web, "      if(NativeBridge.mediaSample==='refresh'){\n"
                            + sample + "      }else{\n" + web + "      }\n"))

def character_inputs(main_dir):
    # Preserve product parsing, duplicate names, persistence, avatar storage
    # and link creation. Only the file selection and the share receiver are local.
    card = main_dir / 'ets/platform/CharacterFiles.ets'
    select = 'await new picker.DocumentViewPicker(context).select({maxSelectNumber:1})'
    source = once(card.read_text(), select, 'NativeBridge.trialRole&&NativeBridge.trialPicker?' +
                  'NativeBridge.trialPicker.character({maxSelectNumber:1}):' + select)
    source = once(source, 'await readCardBytes(selected[0])',
                  'await readCardBytes(NativeBridge.trialRole&&NativeBridge.trialPicker?' +
                  'NativeBridge.trialPicker.resolve(selected[0]):selected[0])')
    card.write_text("import { NativeBridge } from './NativeBridge';\n" + source)

    index = main_dir / 'ets/pages/Index.ets'
    share = """    if(NativeBridge.trialRole==='roleShare'){
      this.controller.ports.shareSelectionText=async(link:string):Promise<void>=>{
        const result=previewCharacterLink(link,new NativeCardEncoding());
        if(result.name!=='Nova'||result.creator!=='Field Notes'||!result.cardJson)throw Error('wrong role link');
        this.trialSharedRole=link;
      };
    }
"""
    page = once(index.read_text(), 'struct Index {', "struct Index {\n  @State private trialSharedRole:string='';")
    start = '    this.controller = FoundationHost.get(context).controller;\n'
    page = once(page, start, start + share)
    shell = """        PangShellWorkspace({controller:this.controller,keyboardVisible:this.keyboardVisible,
          preferredVp:this.preferredVp,onResizeEnd:(width:number)=>this.resize(width)})"""
    page = once(page, shell, """        if(NativeBridge.trialRole==='roleShare'){
          Stack({alignContent:Alignment.Bottom}){
""" + shell + """
            if(this.trialSharedRole){
              Text(this.trialSharedRole).maxLines(1).id('character-fixture-shared-link')
                .backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_text_primary'))
                .width('100%').height(48).onClick(()=>{this.trialSharedRole='';})
            }
          }.width('100%').height('100%')
        }else{
""" + shell + """
        }""")
    index.write_text("""import { NativeBridge } from '../platform/NativeBridge';
import { NativeCardEncoding } from '../platform/CharacterFiles';
import { previewCharacterLink } from '../core/pang/library/characterCodec';
""" + page)

def attachment_inputs(main_dir, overlay):
    # 如同在系统中选取一个文件。只改副本，不预先写会话，也不替换文档或技能解析器。
    import re
    platform = main_dir / 'ets/platform'
    shutil.copy(overlay / 'TrialAttachmentPicker.ets', platform)
    fixture = (main_dir / 'ets/pages/FoundationPreview.ets').read_text()
    link, = re.findall(r"pickSkill:async\(\)=>reviewSkillLink\('etax://skill/v1#([\w-]+)'", fixture)
    data = base64.urlsafe_b64decode(link + '=' * (-len(link) % 4))
    (platform / 'TrialSkillZip.ts').write_text("export const trialSkillZip = '" + base64.b64encode(data).decode('ascii') + "';\n")

    store = platform / 'pang/media/ChatAttachmentStore.ets'
    original = 'await new picker.DocumentViewPicker(this.context).select(options)'
    folder = 'const picked=this.checkedSelection(' + original + ');'
    source = once(store.read_text(), folder,
                  'const picked=this.checkedSelection(NativeBridge.trialPicker?NativeBridge.trialPicker.folder(options):' + original + ');')
    photos = '(await new photoAccessHelper.PhotoViewPicker().select(options)).photoUris'
    source = once(source, photos, 'NativeBridge.trialPicker?NativeBridge.trialPicker.photos(options):' + photos)
    for method, arg in [('lstat','target'), ('lstat','child'), ('listFile','uri'), ('open','uri')]:
        old = 'fs.' + method + '(' + arg
        source = once(source, old, 'fs.' + method + '(NativeBridge.trialPicker?NativeBridge.trialPicker.resolve(' + arg + '):' + arg)
    store.write_text("import { NativeBridge } from '../../NativeBridge';\n" + source)

    skill = platform / 'ImportSkill.ets'
    select = 'await new picker.DocumentViewPicker(context).select(options)'
    source = once(skill.read_text(), select, 'NativeBridge.trialPicker?NativeBridge.trialPicker.skill(options):' + select)
    source = once(source, 'fs.open(selected[0],',
                  'fs.open(NativeBridge.trialPicker?NativeBridge.trialPicker.resolve(selected[0]):selected[0],')
    skill.write_text("import { NativeBridge } from './NativeBridge';\n" + source)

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
    # Only the search transport in this disposable business host. The real
    # tool registry, controller, result parser and conversation store stay live.
    shutil.copy(overlay / 'SampleSearch.ets', main_dir / 'ets/platform')
    tools_host = main_dir / 'ets/platform/FoundationHost.ets'
    source = tools_host.read_text()
    for prefix in ('return ', 'const tools='):
        source = once(source, prefix + 'productTools(new HarmonyHttpTransport(logToolNetwork)',
                      prefix + 'productTools(new SampleSearch(logToolNetwork)')
    tools_host.write_text("import { SampleSearch } from './SampleSearch';\n" + source)
    table_samples(main_dir)
    media_outputs(main_dir, overlay)
    media_services(main_dir, overlay)
    browser_refresh_sample(main_dir)

    attachment_inputs(main_dir, overlay)
    character_inputs(main_dir)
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
    # This goes only into the disposable app. Leave the default no-service
    # emulator path intact for all other scenes, including restarts.
    shutil.copy(overlay / 'SampleSpeech.ets', main_dir / 'ets/platform/SampleSpeech.ets')
    voice = main_dir / 'ets/platform/VoiceDevice.ets'
    before = once(voice.read_text(), 'available:boolean=SpeechService.supported;',
                  'available:boolean=NativeBridge.trialSpeech||SpeechService.supported;')
    before = once(before, 'service:SpeechService=new SpeechService();',
                  'service:SpeechService=NativeBridge.trialSpeech?new SampleSpeech():new SpeechService();')
    voice.write_text("import { NativeBridge } from './NativeBridge';\nimport { SampleSpeech } from './SampleSpeech';\n" + before)
    # The disposable app alone rejects one role read. The real repository,
    # query, command selection and every subsequent database access stay intact.
    role = main_dir / 'ets/platform/PangLocalRoles.ets'
    original = "new DatabaseDocumentStorage(db,'pang_local_role_library_v1')"
    wrapped = "NativeBridge.rejectCommandRole?new CommandRoleStorage(db,'pang_local_role_library_v1'):" + original
    roles = once(role.read_text(), original, wrapped)
    roles = once(roles, ",uuid,defaultCharacter);", ",():string=>NativeBridge.characterId(uuid),defaultCharacter);")
    role.write_text("import { NativeBridge } from './NativeBridge';\n" + roles + """
class CommandRoleStorage extends DatabaseDocumentStorage {
  async read():Promise<string>{
    if(NativeBridge.rejectCommandRole){
      NativeBridge.rejectCommandRole=false;
      throw Error('First command role read unavailable');
    }
    return super.read();
  }
}
""")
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
    # Both one-shot read failures share the same database adapter in the test
    # copy. Each only affects its own key and seed. Retry reads the real store.
    read = '  read():Promise<string>{return this.db.read(this.key);}'
    storage.write_text(once(storage.read_text(), read, """  private galleryReadAttempted:boolean=false;
  read():Promise<string>{
    if(this.key==='pang_model_presets_v1' && NativeBridge.refusePresetRead()){
      return Promise.reject(new Error('Native test preset storage unavailable'));
    }
    if(this.key==='pang_image_studio'&&NativeBridge.trialImages&&!this.galleryReadAttempted){
      this.galleryReadAttempted=true;
      return Promise.reject(new Error('Native test gallery unavailable'));
    }
    return this.db.read(this.key);
  }"""))
    write = 'write(raw:string):Promise<void>{return this.db.write(this.key,raw);}'
    storage.write_text(once(storage.read_text(), write, """write(raw:string):Promise<void>{
    if(this.key==='speech_preferences' && NativeBridge.refuseChatSpeechWrite(raw)){
      return Promise.reject(new Error('Native test speech storage unavailable'));
    }
    return this.db.write(this.key,raw);
  }"""))
    pages = main_dir / 'resources/base/profile/main_pages.json'
    listed = json.loads(pages.read_text())['src']
    # The installed test build also exercises Gallery49 and Preview49
    # components. Use the same page selection as the runner, including the
    # Index override for a full journey. Never modify the product manifest.
    from drive import device_page
    from plan import PROJECT, scenes
    files = {'pages/' + p.stem for p in (main_dir / 'ets/pages').glob('*.ets')}
    required = {device_page(json.loads((PROJECT / path).read_text()))
                for path in scenes('refs/heads/harmony/pang')}
    missing = required - files
    if missing:
        raise SystemExit('缺少场景入口文件 ' + ', '.join(sorted(missing)))
    extra = sorted(required | {p for p in files if p.endswith('Preview')})
    pages.write_text(json.dumps({'src': listed + [p for p in extra if p not in listed]}))
    # 留证据的截图是检查程序截的，不是用户截的：平时不让它叫出「问这张图」的胶囊，
    # 免得盖住要点的东西。写了 shotPrompt 的场景照常响应，专门检查这颗胶囊。
    pill = main_dir / 'ets/ui/pang/shell/ScreenQuestionPill49.ets'
    listen = "main.on('screenshot',this.captured);"
    pill.write_text("import { NativeBridge } from '../../../platform/NativeBridge';\n" +
                    once(pill.read_text(), listen, 'if(NativeBridge.shots)' + listen))
    # PangDesktopWorkspacePreview is the *unscaled* 48dp target fixture.
    # Its Page already sets unitRatio=1. Make the window use the same units.
    # The adjusted 44dp fixture, Index and every other page keep normal scaling.
    appearance = main_dir / 'ets/platform/EtaAppearance.ets'
    density = 'const density=compactDensity49(baseline,size.width);'
    fixed = "const density=NativeBridge.content()==='pages/PangDesktopWorkspacePreview'?baseline:compactDensity49(baseline,size.width);"
    appearance.write_text("import { NativeBridge } from './NativeBridge';\n" +
                          once(appearance.read_text(), density, fixed))
    ability = main_dir / 'ets/entryability/EntryAbility.ets'
    text = ability.read_text()
    text = once(text, "import { FoundationHost } from '../platform/FoundationHost';",
                "import { FoundationHost } from '../platform/FoundationHost';\nimport { NativeBridge } from '../platform/NativeBridge';")
    text = once(text, '    TrialPlatform.launched(launch);\n', '    TrialPlatform.launched(launch);\n    NativeBridge.launched(this.context, want);\n')
    text = once(text, "await stage.loadContent('pages/Index');", 'await stage.loadContent(NativeBridge.content());NativeBridge.start(stage, this.context);')
    ability.write_text(text)
    import task_samples
    task_samples.apply(main_dir, overlay, once)

if __name__ == '__main__':
    if sys.argv[1] == '--services': emulator_services(Path(sys.argv[2]) / 'entry/src/main')
    else: main(*sys.argv[1:3])
