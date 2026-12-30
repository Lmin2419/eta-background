// 原生验收专用（只进一次性目录里的安装包）：把 PANG 自己的界面树写到自己的文件夹，给验收脚本找按钮用。
// 只看得到本应用的界面；不进产品包，不需要任何权限。
import { common, ConfigurationConstant, Want } from '@kit.AbilityKit';
import { KeyboardAvoidMode, UIContext, window } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { fileIo } from '@kit.CoreFileKit';
import { i18n } from '@kit.LocalizationKit';
import { relationalStore } from '@kit.ArkData';
import { BusinessError } from '@kit.BasicServicesKit';

import { CatalogCache } from '../core/eta/communityCatalog';
import { wordPreviewBase64 } from '../core/pang/media/wordPreviewFixture';

export class NativeBridge {
  static seed: boolean = true;
  static syntheticProfiles: boolean = false;
  static reasoningModel: boolean = false;
  static old: boolean = false;
  private static rejectChatSpeechWrite: boolean = false;
  static refuseChatSpeechWrite(raw: string): boolean {
    // The user first saves a real synthesis service. Reject only the first
    // attempt to turn on chat speech, before the SQLite write takes place.
    if (!NativeBridge.rejectChatSpeechWrite) return false;
    const speech = JSON.parse(raw) as Record<string, Object>;
    if (speech.chatAutoSpeak !== true) return false;
    NativeBridge.rejectChatSpeechWrite = false;
    return true;
  }
  private static rejectAtPresetRead: number = 0;
  static refusePresetRead(): boolean {
    if (NativeBridge.rejectAtPresetRead === 0) return false;
    NativeBridge.rejectAtPresetRead--;
    return NativeBridge.rejectAtPresetRead === 0;
  }
  private static page: string = 'pages/Index';
  private static filesDir: string = '';
  private static dark: boolean = false;
  private static front: boolean = false;
  private static last: string = '';
  private static catalogUpgrade: common.UIAbilityContext | undefined = undefined;

  static launched(context: common.UIAbilityContext, want: Want): void {
    NativeBridge.filesDir = context.filesDir;
    NativeBridge.rejectChatSpeechWrite = want.parameters?.pangSeed === 'rejectChatSpeechWrite';
    // The first read initializes the app. Only the next read, from the open
    // model picker, fails. Retry, save and restart use the real SQLite data.
    NativeBridge.rejectAtPresetRead = want.parameters?.pangSeed === 'rejectPresetRead' ? 2 : 0;
    void NativeBridge.probe(context.filesDir);
    const page = want.parameters?.pangPage;
    if (typeof page === 'string' && page.startsWith('pages/')) NativeBridge.page = page;
    NativeBridge.dark = want.parameters?.pangColor === 'dark';
    NativeBridge.old = want.parameters?.pangOld === 'yes';
    NativeBridge.seed = want.parameters?.pangSeed !== 'no';
    NativeBridge.syntheticProfiles = want.parameters?.pangSeed === 'syntheticProfiles';
    NativeBridge.reasoningModel = want.parameters?.pangSeed === 'reasoning';
    NativeBridge.catalogUpgrade = want.parameters?.pangSeed === 'catalogUpgrade' ? context : undefined;
    // 场景按中文写；用户在应用里自己选过语言就不动。
    try {
      // 记下刚装好时的语言。和它一样就是没选过，按中文开；不一样就是用户自己选过，不动。
      const kept = context.filesDir + '/pang-first-language', now = i18n.System.getAppPreferredLanguage();
      if (!fileIo.accessSync(kept)) {
        const file = fileIo.openSync(kept, fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.CREATE);
        fileIo.writeSync(file.fd, now); fileIo.closeSync(file);
      }
      if (fileIo.readTextSync(kept) === now) context.getApplicationContext().setLanguage('zh-Hans-CN');
    } catch (_) {}
  }
  /** 预览里试不出来的：系统接口碰到空内容会怎样。只写一次，跑完由验收脚本收走。 */
  private static async probe(dir: string): Promise<void> {
    const lines: string[] = [];
    const say = (name: string, error: Error): void => { lines.push(name + ' 报错 ' + (error as BusinessError).code + ' ' + error.message); };
    try {
      const empty: Uint8Array | undefined = new util.TextEncoder().encodeInto('');
      lines.push('encodeInto 空文字 ' + (empty === undefined ? '返回 undefined' : '长度 ' + empty.length));
    } catch (error) { say('encodeInto 空文字', error as Error); }
    try {
      const digest = cryptoFramework.createMd('SHA256');
      await digest.update({ data: new Uint8Array(0) });
      lines.push('Md.update 空数据 可以，结果长度 ' + (await digest.digest()).data.length);
    } catch (error) { say('Md.update 空数据', error as Error); }
    try {
      lines.push('decodeToString 空数据 长度 ' + util.TextDecoder.create('utf-8').decodeToString(new Uint8Array(0)).length);
    } catch (error) { say('decodeToString 空数据', error as Error); }
    try {
      const file = fileIo.openSync(dir + '/pang-probe.txt', fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC);
      fileIo.writeSync(file.fd, lines.join('\n') + '\n'); fileIo.closeSync(file);
    } catch (_) {}
  }
  /** Reproduce a recent cache written by the earlier catalog. Insert only on a fresh test install. */
  private static async restoreCatalog(db: relationalStore.RdbStore): Promise<void> {
    const context = NativeBridge.catalogUpgrade;
    if (!context) return;
    NativeBridge.catalogUpgrade = undefined;
    if (NativeBridge.old || !NativeBridge.seed || NativeBridge.page !== 'pages/Index') {
      throw Error('Expected a fresh catalog upgrade test');
    }
    const bytes = await context.resourceManager.getRawFileContent('catalog/models-dev-api.json');
    const raw = util.TextDecoder.create('utf-8', {fatal:true}).decodeToString(bytes);
    if (!raw) throw Error('Missing previous catalog snapshot');
    const cached: CatalogCache = {raw:raw, fetchedAt:Date.now()};
    await db.executeSql('INSERT INTO documents(id,payload) VALUES(?,?)', ['eta_community_catalog', JSON.stringify(cached)]);
  }
  /** 照 0.9 的写法放三条编好的老对话，看新版打开时搬不搬得过来。已经有对话记录就不放。 */
  static async oldChats(db: relationalStore.RdbStore): Promise<void> {
    await NativeBridge.restoreCatalog(db);
    if (!NativeBridge.old) return;
    const found = await db.querySql("SELECT id FROM documents WHERE id='conversation_meta'");
    try { if (found.goToFirstRow()) return; } finally { found.close(); }
    // 老记录 + 无示例模型是独立的附件场景，保留原来五个会话的数量和位置。
    if (!NativeBridge.seed) { await NativeBridge.oldMedia(db); return; }
    const long = ('旧版长回复，' + '这一段和平时的回复差不多长。'.repeat(4) + '\\n\\n').repeat(200) + '到此为止', many = '旧版很多段。\\n\\n'.repeat(1500) + '到此为止', solid = '旧版一整段 '.repeat(4000) + '到此为止';
    const turn = (id: string, ask: string, reply: string, at: number): string =>
      `{"id":"${id}","request":"${ask}","reply":"${reply}","status":"completed","mode":"chat","modelLabel":"示例模型","startedAt":${at},"endedAt":${at + 900},"steps":[],"notice":"","reasoning":"","revisionOf":"","usage":{"input":12,"output":3,"total":15},"contextNote":"","attachments":[]}`;
    const now = Date.now();
    const chat = (id: string, title: string, at: number, extra: string, turns: string[]): string[] =>
      [id, `{"id":"${id}","title":"${title}","createdAt":${at},"updatedAt":${at + 1000},"profileId":"","mode":"chat"${extra},"turns":[${turns.join(',')}]}`];
    const rows: string[][] = [
      chat('old-1', '旧版第一条', now - 60000, '', [turn('t1', '旧问题一', '旧回答一', now - 60000), turn('t2', '旧问题二', '旧回答二', now - 59000)]),
      chat('old-2', '旧版很长的一条', now - 120000, '', [turn('t3', '旧长问题', long, now - 120000)]),
      chat('old-5', '旧版一千五百段的一条', now - 140000, '', [turn('t6', '旧多段问题', many, now - 140000)]),
      chat('old-4', '旧版不换行的一条', now - 150000, '', [turn('t5', '旧整段问题', solid, now - 150000)]),
      chat('old-3', '旧版归档的一条', now - 180000, ',"archived":true', [turn('t4', '旧归档问题', '旧归档回答', now - 180000)])];
    for (const row of rows) await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', row);
    await db.executeSql('INSERT INTO documents(id,payload) VALUES(?,?)', ['conversation_meta', '{"version":1,"selectedId":"old-1"}']);
  }
  private static async oldMedia(db: relationalStore.RdbStore): Promise<void> {
    const directory = NativeBridge.filesDir + '/chat-attachments/old-media';
    fileIo.mkdirSync(directory, true);
    const alias = '00000000-0000-4000-8000-00000000000';
    const readme = alias + '1.txt', missing = alias + '2.txt', preview = alias + '3.png', broken = alias + '4.txt';
    const save = (name: string, bytes: Uint8Array, folder: string = directory): void => {
      const file = fileIo.openSync(folder + '/' + name,
        fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.NOFOLLOW);
      try {
        if (fileIo.writeSync(file.fd, bytes.buffer) !== bytes.byteLength) throw Error('旧版附件写入不完整');
        fileIo.fsyncSync(file.fd);
      } finally { fileIo.closeSync(file); }
    };
    save(readme, new util.TextEncoder().encodeInto('Synthetic old attachment.'));
    save(preview, new util.Base64Helper().decodeSync('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII='));
    // 另一个文件存在，但正文不是合法的 UTF-8。
    save(broken, new Uint8Array([0xc3, 0x28]));
    // 故意只保留第二个文件的引用。单个附件已丢失时，正文和别的附件仍须可读。
    const keys = JSON.stringify([readme + '~readme.txt', missing + '~missing.txt', preview + '~preview.png', broken + '~broken.txt']);
    const at = Date.now() - 60000;
    const turn = `{"id":"t7","request":"读取附件","reply":"中断前保留的回答","status":"running","mode":"chat","modelLabel":"示例模型","startedAt":${at},"steps":[],"notice":"","reasoning":"","revisionOf":"","contextNote":"","attachments":${keys}}`;
    const chat = `{"id":"old-media","title":"旧版附件恢复","createdAt":${at},"updatedAt":${at},"profileId":"","mode":"chat","turns":[${turn}]}`;
    await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', ['old-media', chat]);
    // Independent legacy conversations keep the original image, text and missing-file fixture intact.
    const word = new util.Base64Helper().decodeSync(wordPreviewBase64);
    for (let i = 0; i < 2; i++) {
      const id = 'old-word-' + i, title = i === 0 ? '旧版分页文档' : '旧版损坏文档';
      const folder = NativeBridge.filesDir + '/chat-attachments/' + id;
      fileIo.mkdirSync(folder, true);
      const aliasName = alias + String(5 + i) + '.docx';
      save(aliasName, i === 0 ? word : word.slice(0, 12), folder);
      const ref = aliasName + (i === 0 ? '~pages.docx' : '~bad.docx');
      const time = at - 1000 * (i + 1);
      const message = `{"id":"word-${i}","request":"${title}","reply":"文档已附上","status":"completed","mode":"chat","modelLabel":"示例模型","startedAt":${time},"endedAt":${time + 500},"steps":[],"notice":"","reasoning":"","revisionOf":"","contextNote":"","attachments":["${ref}"]}`;
      const payload = `{"id":"${id}","title":"${title}","createdAt":${time},"updatedAt":${time},"profileId":"","mode":"chat","turns":[${message}]}`;
      await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', [id, payload]);
    }
    await db.executeSql('INSERT INTO documents(id,payload) VALUES(?,?)', ['conversation_meta', '{"version":1,"selectedId":"old-media"}']);
  }
  static content(): string { return NativeBridge.page; }

  static start(stage: window.WindowStage, context: common.UIAbilityContext): void {
    const main = stage.getMainWindowSync(), ui: UIContext = main.getUIContext(), dir = context.filesDir;
    NativeBridge.front = true;
    stage.on('windowStageEvent', (event: window.WindowStageEventType): void => {
      if (event === window.WindowStageEventType.ACTIVE) NativeBridge.front = true;
      if (event === window.WindowStageEventType.INACTIVE || event === window.WindowStageEventType.HIDDEN) NativeBridge.front = false;
    });
    if (NativeBridge.dark) {
      context.getApplicationContext().setColorMode(ConfigurationConstant.ColorMode.COLOR_MODE_DARK);
      AppStorage.setOrCreate('darkTheme', true);
    }
    // 正式页面开机时就设了这一条；单个部件的小页面没有，补上才和正式页面一样避让键盘。
    if (NativeBridge.page !== 'pages/Index') ui.setKeyboardAvoidMode(KeyboardAvoidMode.RESIZE);
    const ask = dir + '/pang-native-ask';
    setInterval((): void => {
      try {
        if (!fileIo.accessSync(ask)) return;
        const id = fileIo.readTextSync(ask).trim();
        if (!id || id === NativeBridge.last) return;
        NativeBridge.last = id;
        const part = dir + '/pang-native-part', file = fileIo.openSync(part, fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC);
        fileIo.writeSync(file.fd, (NativeBridge.front ? 'front ' : 'away ') + main.getWindowAvoidArea(window.AvoidAreaType.TYPE_KEYBOARD).bottomRect.height + '\n' + ui.getFilteredInspectorTree());
        fileIo.closeSync(file);
        fileIo.renameSync(part, dir + '/pang-native-tree-' + id);
      } catch (_) {}
    }, 60);
  }
}
