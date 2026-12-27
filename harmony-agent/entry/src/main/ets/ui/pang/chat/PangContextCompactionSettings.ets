// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Existing app-owned persisted preference only; no new model request or execution.
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../../eta/components/MiuixScaffoldPage';
import {EtaPreferenceGroup,EtaPreferenceGroupTitle} from '../../eta/components/EtaPreferenceStyle';
import {EtaSwitchPreference} from '../../eta/components/EtaSelectionPreferences';
@Component
export struct PangContextCompactionSettings {
 @Prop state:ShellState=emptyShellState();
 controller:FoundationController|undefined=undefined;
 private available():boolean{return this.state.ready&&!this.state.busy&&!!this.controller?.ports.runtimePreferences;}
 private setAutomatic(enabled:boolean):void{const c=this.controller;if(!c?.ports.runtimePreferences)return;const snap=c.snapshot(),top=snap.linePages[snap.linePages.length-1];if(!snap.ready||snap.busy||top?.name!=='ContextCompactionSettings'||snap.runtimePreferences.autoCompactionEnabled===enabled)return;void c.updateRuntimePreferences({autoCompactionEnabled:enabled});}
 @Builder private switchRow(){EtaSwitchPreference({title:$r('app.string.settings_auto_compaction'),checked:this.state.runtimePreferences.autoCompactionEnabled,isEnabled:this.available(),onCheckedChange:(enabled:boolean)=>this.setAutomatic(enabled)})}
 @Builder private content(){
  EtaPreferenceGroupTitle({title:$r('app.string.compaction_settings_group')})
  EtaPreferenceGroup({content:()=>{this.switchRow();}})
  Text(){Span($r('app.string.compaction_settings_background'));Span(' · ');Span($r('app.string.eta_port_unavailable'))}.width('100%').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:S.Dp8})
 }
 build(){MiuixScaffoldPage({title:$r('app.string.compaction_settings_title'),blurEnabled:this.state.appearance.blurEnabled,content:()=>{this.content();},onBack:()=>{this.controller?.back();}})}
}
