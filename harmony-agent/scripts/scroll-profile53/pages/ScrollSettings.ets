// ScrollFrameProfileTest.settings @ 263f2bc56. Preview-only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { emptyShellState, ShellState } from '../core/foundation/controller';
import { AppearanceSettingsScreen } from '../ui/eta/screens/AppearanceSettingsScreen';
import { registerEtaFonts } from '../platform/EtaFonts';

@Entry
@Component
struct ScrollSettings {
  private state:ShellState=emptyShellState();
  aboutToAppear():void {
    registerEtaFonts(this.getUIContext());
    this.state.ready=true;
  }
  build(){Column(){AppearanceSettingsScreen({state:this.state})}.width('100%').height('100%')}
}
