// Ported from ui/screens/memory/AgentMemoryScreen.kt (MemorySettingsGroup) @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaSwitchPreference } from '../../eta/components/EtaSelectionPreferences';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';

@Component
export struct ChatMemoryPreferences {
  @Prop enabledMemory:boolean=false;
  @Prop loading:boolean=false;
  @Prop coreBudgetChars:number=8000;
  onToggle:(value:boolean)=>void=()=>{};
  build(){
    Column(){
      EtaSwitchPreference({title:$r('app.string.ui_enable_memory_4b69b7'),
        summary:$r('app.string.layout_memory_off'),checked:this.enabledMemory,isEnabled:!this.loading,
        onCheckedChange:(value:boolean)=>this.onToggle(value)})
      EtaPreferenceDivider({hasLeading:false})
      EtaPreferenceRow({title:$r('app.string.layout_memory_per_turn'),
        summary:$r('app.string.layout_memory_budget_summary',this.coreBudgetChars.toLocaleString())})
    }
  }
}
