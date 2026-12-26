// PANG 原创代码：闪控球单独试验包。
import { UIAbility } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';

export default class EntryAbility extends UIAbility {
  onWindowStageCreate(stage: window.WindowStage): void {
    stage.loadContent('pages/Index').catch((error: Error): void => { console.error('[ball] ' + error.message); });
  }
  onForeground(): void { AppStorage.setOrCreate('front', true); }
  onBackground(): void { AppStorage.setOrCreate('front', false); }
}
