// 原生验收专用（只进一次性目录里的安装包）：把 PANG 自己的界面树写到自己的文件夹，给验收脚本找按钮用。
// 只看得到本应用的界面；不进产品包，不需要任何权限。
import { common, ConfigurationConstant, Want } from '@kit.AbilityKit';
import { KeyboardAvoidMode, UIContext, window } from '@kit.ArkUI';
import { fileIo } from '@kit.CoreFileKit';
import { i18n } from '@kit.LocalizationKit';
import { relationalStore } from '@kit.ArkData';

export class NativeBridge {
  static seed: boolean = true;
  static old: boolean = false;
  private static page: string = 'pages/Index';
  private static dark: boolean = false;
  private static front: boolean = false;
  private static last: string = '';

  static launched(context: common.UIAbilityContext, want: Want): void {
    const page = want.parameters?.pangPage;
    if (typeof page === 'string' && page.startsWith('pages/')) NativeBridge.page = page;
    NativeBridge.dark = want.parameters?.pangColor === 'dark';
    NativeBridge.old = want.parameters?.pangOld === 'yes';
    NativeBridge.seed = want.parameters?.pangSeed !== 'no';
    // 场景按中文写；用户在应用里自己选过语言就不动。
    try {
      if (i18n.System.getAppPreferredLanguage() !== 'en-US') context.getApplicationContext().setLanguage('zh-Hans-CN');
    } catch (_) {}
  }
  /** 照 0.9 的写法放三条编好的老对话，看新版打开时搬不搬得过来。已经有对话记录就不放。 */
  static async oldChats(db: relationalStore.RdbStore): Promise<void> {
    if (!NativeBridge.old) return;
    const found = await db.querySql("SELECT id FROM documents WHERE id='conversation_meta'");
    try { if (found.goToFirstRow()) return; } finally { found.close(); }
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
