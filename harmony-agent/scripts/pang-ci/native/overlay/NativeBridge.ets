// 原生验收专用（只进一次性目录里的安装包）：把 PANG 自己的界面树写到自己的文件夹，给验收脚本找按钮用。
// 只看得到本应用的界面；不进产品包，不需要任何权限。
import { common, ConfigurationConstant, Want } from '@kit.AbilityKit';
import { KeyboardAvoidMode, UIContext, window } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { fileIo, fileUri } from '@kit.CoreFileKit';
import { i18n } from '@kit.LocalizationKit';
import { relationalStore } from '@kit.ArkData';
import { BusinessError } from '@kit.BasicServicesKit';

import { WorkspaceStore } from './WorkspaceStore';
import { TrialAttachmentPicker } from './TrialAttachmentPicker';
import { CatalogCache } from '../core/eta/communityCatalog';
import { wordPreviewBase64 } from '../core/pang/media/wordPreviewFixture';

import { TrialBackupPicker } from './TrialBackupPicker';
import { SampleImages } from './SampleImages';
import { SampleAlbum, SampleClipboard } from './SampleOutputs';
import { trialTableCsv, trialTableXlsx } from './TableSamples';

export class NativeBridge {
  static mediaSample: string = '';
  static trialSpeech: boolean = false;
  static trialImages?: SampleImages;
  static trialClipboard?: SampleClipboard;
  static trialAlbum?: SampleAlbum;

  static trialBackup?: TrialBackupPicker;
  static trialArtifact: boolean = false;
  private static refusedExport: boolean = false;

  // This stand-in chooses an output URI only. The saved bytes are produced
  // by the chart snapshot, encoder and DataFiles in the installed app.
  static artifactDestination(name: string): string[] {
    if (!NativeBridge.trialArtifact || name !== 'PANG.png') throw Error('unexpected artifact request');
    if (!NativeBridge.refusedExport) {
      NativeBridge.refusedExport = true;
      throw Error('save permission denied');
    }
    const path = NativeBridge.filesDir + '/pang-trial-chart.png';
    if (fileIo.accessSync(path)) throw Error('unexpected existing chart');
    return [fileUri.getUriFromPath(path)];
  }

  static seed: boolean = true;
  private static sampleDocument: boolean = false;

  static trialPicker?: TrialAttachmentPicker;
  static trialRole: string = '';
  private static roleSequence: number = 0;
  static characterId(uuid: () => string): string {
    // The initial character gets its ordinary id. The two cases asserting
    // distinct card ids use the preview's sequence for subsequently saved cards.
    if (NativeBridge.trialRole !== 'roleDefault' && NativeBridge.trialRole !== 'roleImport') return uuid();
    const next = NativeBridge.roleSequence++;
    return next === 0 ? uuid() : 'role-fixture-' + String(next);
  }
  static async prepareDocument(): Promise<void> {
    if (NativeBridge.trialPicker && NativeBridge.seed) await NativeBridge.trialPicker.prepare();
    if (!NativeBridge.sampleDocument || !NativeBridge.seed || NativeBridge.page !== 'pages/Index') return;
    const files = new WorkspaceStore(NativeBridge.filesDir);
    if ((await files.list()).length !== 0) throw new Error('Expected an empty acceptance workspace');
    const lines: string[] = [];
    for (let i = 1; i <= 14; i++) lines.push('Preview row ' + i);
    await files.write('Notes.md', lines.join('\n'));
    NativeBridge.sampleDocument = false;
  }
  static syntheticProfiles: boolean = false;
  static rejectFirstDelete: boolean = false;
  static settingsModels: boolean = false;
  static rejectCommandRole: boolean = false;
  static regenerateModels: boolean = false;
  static reasoningModel: boolean = false;
  static old: boolean = false;
  private static longHistory53: boolean = false;
  static shots: boolean = false;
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
    const media = want.parameters?.pangMedia;
    NativeBridge.mediaSample = NativeBridge.page === 'pages/Index' && typeof media === 'string' &&
      (media === 'voices' || media === 'receipts' || media === 'refresh') ? media : '';
    NativeBridge.dark = want.parameters?.pangColor === 'dark';
    NativeBridge.old = want.parameters?.pangOld === 'yes';
    NativeBridge.longHistory53 = !NativeBridge.old && page === 'pages/Index' && want.parameters?.pangSeed === 'longHistory53';
    NativeBridge.shots = want.parameters?.pangShots === 'yes';
    NativeBridge.seed = want.parameters?.pangSeed !== 'no';
    NativeBridge.sampleDocument = want.parameters?.pangSeed === 'sampleDocument';
    NativeBridge.trialPicker = undefined;
    NativeBridge.trialRole = '';
    NativeBridge.roleSequence = 0;
    if (!NativeBridge.old && NativeBridge.page === 'pages/Index' && want.parameters?.pangBackupRead === undefined) {
      const key = want.parameters?.pangSeed;
      const read = want.parameters?.pangPickerRead;
      if (read === undefined && typeof key === 'string' && (key === 'pickFolder' || key === 'pickPhoto' || key === 'pickSkill')) {
        NativeBridge.trialPicker = new TrialAttachmentPicker(context.filesDir, key.slice(4).toLowerCase());
      } else if (read === undefined && typeof key === 'string' &&
        (key === 'roleDefault' || key === 'roleHero' || key === 'roleImport' || key === 'roleShare')) {
        NativeBridge.trialRole = key;
        NativeBridge.trialPicker = new TrialAttachmentPicker(context.filesDir, key === 'roleHero' ? 'portrait' : 'character');
      } else if (key === 'no' && read === 'skill') {
        // 重开后第 73 步再次导入同一个压缩包，不能补写文件或技能状态。
        NativeBridge.trialPicker = new TrialAttachmentPicker(context.filesDir, 'skill');
      }
    }
    NativeBridge.trialArtifact = want.parameters?.pangSeed === 'trialArtifact' && !NativeBridge.old && NativeBridge.page === 'pages/Index';
    NativeBridge.refusedExport = false;
    NativeBridge.trialBackup = undefined;
    if (NativeBridge.page === 'pages/Index' && !NativeBridge.old) {
      const seed = want.parameters?.pangSeed;
      const read = want.parameters?.pangBackupRead;
      if ((seed === 'trialBackupProtected' || seed === 'trialBackupPlain') && read === undefined) {
        NativeBridge.trialBackup = new TrialBackupPicker(context.filesDir, seed === 'trialBackupProtected', true);
      } else if (seed === 'no' && (read === 'protected' || read === 'plain')) {
        NativeBridge.trialBackup = new TrialBackupPicker(context.filesDir, read === 'protected', false);
      }
    }
    NativeBridge.rejectFirstDelete = want.parameters?.pangSeed === 'rejectFirstDelete';
    NativeBridge.trialSpeech = want.parameters?.pangSeed === 'trialSpeech' && !NativeBridge.old && NativeBridge.page === 'pages/Index';
    NativeBridge.trialImages = want.parameters?.pangSeed === 'trialImages' && !NativeBridge.old &&
      NativeBridge.page === 'pages/Index' ? new SampleImages() : undefined;
    NativeBridge.trialClipboard = undefined;
    NativeBridge.trialAlbum = undefined;
    if (NativeBridge.page === 'pages/Index' && !NativeBridge.old && want.parameters?.pangBackupRead === undefined) {
      if (want.parameters?.pangSeed === 'trialOutputSpeech') {
        NativeBridge.trialSpeech = true;
        NativeBridge.trialClipboard = new SampleClipboard();
      } else if (want.parameters?.pangSeed === 'trialOutputGenerated') {
        NativeBridge.trialImages = new SampleImages();
        NativeBridge.trialAlbum = new SampleAlbum(context.filesDir);
      }
    }
    NativeBridge.syntheticProfiles = want.parameters?.pangSeed === 'syntheticProfiles';
    NativeBridge.settingsModels = want.parameters?.pangSeed === 'settingsModels';
    NativeBridge.rejectCommandRole = want.parameters?.pangSeed === 'rejectCommandRole';
    NativeBridge.regenerateModels = want.parameters?.pangSeed === 'regenerateModels';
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
      if (fileIo.readTextSync(kept) === now) {
        const english = want.parameters?.pangTrialLocale === 'en' &&
          (NativeBridge.page === 'pages/PangDesktopLinkSettingsReferencePreview' || NativeBridge.page === 'pages/Index');
        context.getApplicationContext().setLanguage(english ? 'en-US' : 'zh-Hans-CN');
      }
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
    if (NativeBridge.rejectCommandRole && NativeBridge.page === 'pages/Index') {
      await db.executeSql('INSERT OR IGNORE INTO documents(id,payload) VALUES(?,?)',
        ['pang_local_role_library_v1', '{"version":1,"roles":[{"id":"command-role-51","name":"reader51","description":"Role command sample"}]}']);
    }
    if (!NativeBridge.old && !NativeBridge.longHistory53) return;
    const found = await db.querySql("SELECT id FROM documents WHERE id='conversation_meta'");
    try { if (found.goToFirstRow()) return; } finally { found.close(); }
    if (NativeBridge.longHistory53) {
      await NativeBridge.oldConversation53(db);
      return;
    }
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
  // Independent of the five original upgrade records. Use the old serialized
  // format only, so all migration, paging and reopening are the app's own work.
  private static async oldConversation53(db: relationalStore.RdbStore): Promise<void> {
    const baseTime = Date.now() - 200000;
    const turns: string[] = [];
    for (let i = 1; i <= 132; i++) {
      const label = String(i).padStart(3, '0');
      const started = baseTime + i * 1000;
      turns.push(`{"id":"older53-${label}","request":"旧版提问${label}","reply":"旧版回答${label}","status":"completed","mode":"chat","modelLabel":"示例模型","startedAt":${started},"endedAt":${started + 900},"steps":[],"notice":"","reasoning":"","revisionOf":"","usage":{"input":12,"output":3,"total":15},"contextNote":"","attachments":[]}`);
    }
    const payload = `{"id":"history53","title":"旧版长对话","createdAt":${baseTime},"updatedAt":${baseTime + 133000},"profileId":"","mode":"chat","turns":[${turns.join(',')}]}`;
    await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', ['history53', payload]);
    await db.executeSql('INSERT INTO documents(id,payload) VALUES(?,?)', ['conversation_meta', '{"version":1,"selectedId":"history53"}']);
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
    const pixel = new util.Base64Helper().decodeSync('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=');
    save(preview, pixel);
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
    // An independent old conversation contains only the original files. Grid
    // coordinates, previews and failures must come from the product reader.
    const tableDir = NativeBridge.filesDir + '/chat-attachments/old-table';
    fileIo.mkdirSync(tableDir, true);
    const csv = alias + '7.csv', book = alias + '8.xlsx';
    save(csv, new util.Base64Helper().decodeSync(trialTableCsv), tableDir);
    save(book, new util.Base64Helper().decodeSync(trialTableXlsx), tableDir);
    const tableTime = at - 3000;
    const refs = JSON.stringify([csv + '~quoted.csv', book + '~two-sheets.xlsx']);
    const tableTurn = `{"id":"table-1","request":"表格已上传","reply":"已收到","status":"completed","mode":"chat","modelLabel":"示例模型","startedAt":${tableTime},"endedAt":${tableTime + 500},"steps":[],"notice":"","reasoning":"","revisionOf":"","contextNote":"","attachments":${refs}}`;
    const tableChat = `{"id":"old-table","title":"旧版表格文档","createdAt":${tableTime},"updatedAt":${tableTime},"profileId":"","mode":"chat","turns":[${tableTurn}]}`;
    await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', ['old-table', tableChat]);
    // Only write pre-upgrade input. The second photo was deleted, while the
    // third still exists but has only the PNG signature. Do not fabricate
    // preview state, a retry result, an error code or a gallery position.
    const photoDir = NativeBridge.filesDir + '/chat-attachments/old-photos';
    fileIo.mkdirSync(photoDir, true);
    const first = alias + '1.png', gone = alias + '2.png', cut = alias + '3.png';
    save(first, pixel, photoDir);
    save(cut, pixel.slice(0, 8), photoDir);
    const photoTime = at - 4000;
    const photos = JSON.stringify([first + '~first.png', gone + '~gone.png', cut + '~cut.png']);
    const photoTurn = `{"id":"photos-1","request":"三张照片","reply":"已收到","status":"completed","mode":"chat","modelLabel":"示例模型","startedAt":${photoTime},"endedAt":${photoTime + 500},"steps":[],"notice":"","reasoning":"","revisionOf":"","contextNote":"","attachments":${photos}}`;
    const photoChat = `{"id":"old-photos","title":"旧版三张照片","createdAt":${photoTime},"updatedAt":${photoTime},"profileId":"","mode":"chat","turns":[${photoTurn}]}`;
    await db.executeSql('INSERT INTO conversations(id,payload) VALUES(?,?)', ['old-photos', photoChat]);
    await db.executeSql('INSERT INTO documents(id,payload) VALUES(?,?)', ['conversation_meta', '{"version":1,"selectedId":"old-media"}']);
  }
  static content(): string { return NativeBridge.page; }

  // The caret handle can become the Inspector's only overlay. If that
  // happens, ask the same window for the two mounted controls in this frame.
  // Never replay an old tree or infer focus from the fact a keyboard exists.
  private static inspectWindow(ui: UIContext, keyboard: number): string {
    const tree = ui.getFilteredInspectorTree();
    if (!NativeBridge.regenerateModels || !NativeBridge.front || keyboard <= 0 ||
        tree.includes('"chat-regenerate-search"')) return tree;
    const parts: string[] = [];
    try {
      for (const id of ['chat-regenerate-search', 'chat-regenerate-search-cancel']) {
        const node = ui.getAttachedFrameNodeById(id);
        if (!node || !node.isAttached() || !node.isVisible() || node.getOpacity() <= 0 || node.getId() !== id) return tree;
        const raw = JSON.stringify(node.getInspectorInfo());
        if (!raw || !raw.includes('"$rect"') || !raw.includes('"' + id + '"')) return tree;
        parts.push(raw);
      }
    } catch (_) { return tree; }
    return '{"windowTree":' + tree + ',"attachedSearch":[' + parts.join(',') + ']}';
  }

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
        const keyboard = main.getWindowAvoidArea(window.AvoidAreaType.TYPE_KEYBOARD).bottomRect.height;
        fileIo.writeSync(file.fd, (NativeBridge.front ? 'front ' : 'away ') + keyboard + '\n' + NativeBridge.inspectWindow(ui, keyboard));
        fileIo.closeSync(file);
        fileIo.renameSync(part, dir + '/pang-native-tree-' + id);
      } catch (_) {}
    }, 60);
  }
}
