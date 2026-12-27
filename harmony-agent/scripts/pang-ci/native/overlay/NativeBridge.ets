// 原生验收专用（只进一次性目录里的安装包）：把 PANG 自己的界面树写到自己的文件夹，给验收脚本找按钮用。
// 只看得到本应用的界面；不进产品包，不需要任何权限。
import { common, ConfigurationConstant, Want } from '@kit.AbilityKit';
import { KeyboardAvoidMode, UIContext, window } from '@kit.ArkUI';
import { fileIo } from '@kit.CoreFileKit';
import { i18n } from '@kit.LocalizationKit';

export class NativeBridge {
  static seed: boolean = true;
  private static page: string = 'pages/Index';
  private static dark: boolean = false;
  private static front: boolean = false;
  private static last: string = '';

  static launched(context: common.UIAbilityContext, want: Want): void {
    const page = want.parameters?.pangPage;
    if (typeof page === 'string' && page.startsWith('pages/')) NativeBridge.page = page;
    NativeBridge.dark = want.parameters?.pangColor === 'dark';
    NativeBridge.seed = want.parameters?.pangSeed !== 'no';
    // 场景按中文写；用户在应用里自己选过语言就不动。
    try {
      if (i18n.System.getAppPreferredLanguage() !== 'en-US') context.getApplicationContext().setLanguage('zh-Hans-CN');
    } catch (_) {}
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
