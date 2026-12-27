// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/hub/SettingsHome.kt and ui/SettingsCategory.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangSettingsCategoryKey } from '../../../core/pang/shell/settingsCategories';
import { PangSettingsHome } from '../../pang/shell/PangSettingsHome';

@Component
export struct SettingsScreen {
  @Prop state:ShellState=emptyShellState();
  @Prop category:PangSettingsCategoryKey|''='';
  @Prop localDataAvailable:boolean=false;
  @Prop localDiagnosticsAvailable:boolean=false;
  @Prop localRolesAvailable:boolean=false;
  controller:FoundationController|undefined=undefined;
  onOpenCategory:((key:PangSettingsCategoryKey)=>void)|undefined=undefined;
  onOpenLocalImport:(()=>void)|undefined=undefined;
  onOpenBackupInventory:(()=>void)|undefined=undefined;
  onOpenLocalDiagnostics:(()=>void)|undefined=undefined;
  onOpenLocalRoles:(()=>void)|undefined=undefined;
  onOpenHarmonyEntry:((row:string)=>void)|undefined=undefined;
  onBack:(()=>void)|undefined=undefined;
  build(){PangSettingsHome({state:this.state,category:this.category,controller:this.controller,localDataAvailable:this.localDataAvailable,localDiagnosticsAvailable:this.localDiagnosticsAvailable,localRolesAvailable:this.localRolesAvailable,onOpenCategory:this.onOpenCategory,onOpenLocalImport:this.onOpenLocalImport,onOpenBackupInventory:this.onOpenBackupInventory,onOpenLocalDiagnostics:this.onOpenLocalDiagnostics,onOpenLocalRoles:this.onOpenLocalRoles,onOpenHarmonyEntry:this.onOpenHarmonyEntry,onBack:this.onBack})}
}
