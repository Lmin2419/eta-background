import { UIAbility } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';

export default class EntryAbility extends UIAbility {
  onWindowStageCreate(windowStage: window.WindowStage): void {
    windowStage.loadContent('pages/Index');
  }
  onForeground(): void {
    AppStorage.setOrCreate('probeForeground', true);
  }
  onBackground(): void {
    AppStorage.setOrCreate('probeForeground', false);
  }
  onDestroy(): void {
    AppStorage.setOrCreate('probeForeground', false);
  }
}
