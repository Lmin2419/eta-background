// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {ReasoningEffort} from '../../../core/eta/protocol/providerTypes';
import {auxiliaryModels} from '../../../core/pang/chat/conversationTitle';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../../eta/components/MiuixScaffoldPage';
import {EtaPreferenceDivider,EtaPreferenceGroup,EtaPreferenceGroupTitle} from '../../eta/components/EtaPreferenceStyle';
import {EtaDropdownItem,EtaOverlayDropdownPreference,dropdownTextScale} from '../../eta/components/EtaDropdownPreference';
import {EtaSwitchPreference} from '../../eta/components/EtaSelectionPreferences';
import {AuxiliaryModelPicker} from './ConversationTitleSettings';

@Component
export struct PangContextCompactionSettings {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  private readonly startOptions:number[]=[50,60,70];
  private readonly keepOptions:number[]=[2,4,6];
  private available():boolean{return this.state.ready&&!this.state.busy&&!!this.controller?.ports.runtimePreferences;}
  private enabledBackground():boolean{return this.available()&&this.state.runtimePreferences.backgroundCompaction!==false;}
  private setAutomatic(enabled:boolean):void{
    const c=this.controller;if(!c?.ports.runtimePreferences)return;
    const snap=c.snapshot(),top=snap.linePages[snap.linePages.length-1];
    if(!snap.ready||snap.busy||top?.name!=='ContextCompactionSettings'||snap.runtimePreferences.autoCompactionEnabled===enabled)return;
    void c.updateRuntimePreferences({autoCompactionEnabled:enabled});
  }
  private editable(requireBackground:boolean):FoundationController|undefined{
    const c=this.controller;if(!c?.ports.runtimePreferences)return undefined;
    const state=c.snapshot();
    if(!state.ready||state.busy||state.linePages[state.linePages.length-1]?.name!=='ContextCompactionSettings')return undefined;
    if(requireBackground&&state.runtimePreferences.backgroundCompaction===false)return undefined;
    return c;
  }
  private selected(options:number[],current:number):number{
    const index=options.indexOf(current);
    return index<0?1:index;
  }
  private selectThreshold(index:number,keep:boolean):void{
    const options=keep?this.keepOptions:this.startOptions;
    if(!Number.isInteger(index)||index<0||index>=options.length)return;
    const c=this.editable(true);if(!c)return;
    if(keep)void c.updateRuntimePreferences({keepRecentTurns:options[index]});
    else void c.updateRuntimePreferences({startPercent:options[index]});
  }
  private thresholds():EtaDropdownItem[]{
    return this.startOptions.map(value=>new EtaDropdownItem(String(value),String(value)+'%'));
  }
  private turns():EtaDropdownItem[]{
    return this.keepOptions.map(count=>new EtaDropdownItem(String(count),$r('app.string.compaction_settings_keep_turns',count)));
  }
  @Builder private switches(){
    EtaSwitchPreference({controlId:'compaction-auto',title:$r('app.string.settings_auto_compaction'),checked:this.state.runtimePreferences.autoCompactionEnabled,
      isEnabled:this.available(),onCheckedChange:(enabled:boolean)=>this.setAutomatic(enabled)})
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({controlId:'compaction-background',title:$r('app.string.compaction_settings_background'),summary:$r('app.string.compaction_settings_background_summary'),
      checked:this.state.runtimePreferences.backgroundCompaction!==false,isEnabled:this.available(),
      onCheckedChange:(value:boolean)=>{void this.editable(false)?.updateRuntimePreferences({backgroundCompaction:value});}})
  }
  @Builder private model(){
    AuxiliaryModelPicker({state:this.state,modelTitle:$r('app.string.compaction_settings_model'),customEffortOnly:true,
      modelKey:this.state.runtimePreferences.compactionModel||'',effort:this.state.runtimePreferences.compactionEffort??null,
      isEnabled:this.enabledBackground(),onChange:(key:string,effort:ReasoningEffort|null)=>{
        void this.editable(true)?.updateRuntimePreferences({compactionModel:key,compactionEffort:effort});
      }})
    EtaPreferenceDivider({hasLeading:false})
    EtaOverlayDropdownPreference({controlId:'compaction-start',settingsScale:dropdownTextScale(this.getUIContext()),reserveChoiceSpace:true,
          title:$r('app.string.compaction_settings_start'),
      items:this.thresholds(),selectedIndex:this.selected(this.startOptions,this.state.runtimePreferences.startPercent??60),
      isEnabled:this.enabledBackground(),onSelectedIndexChange:(index:number)=>this.selectThreshold(index,false)})
    EtaPreferenceDivider({hasLeading:false})
    EtaOverlayDropdownPreference({controlId:'compaction-keep',settingsScale:dropdownTextScale(this.getUIContext()),reserveChoiceSpace:true,
          title:$r('app.string.compaction_settings_keep'),
      items:this.turns(),selectedIndex:this.selected(this.keepOptions,this.state.runtimePreferences.keepRecentTurns??4),
      isEnabled:this.enabledBackground(),onSelectedIndexChange:(index:number)=>this.selectThreshold(index,true)})
  }
  @Builder private content(){
    EtaPreferenceGroupTitle({title:$r('app.string.compaction_settings_group')})
    EtaPreferenceGroup({content:()=>{this.switches();}})
    EtaPreferenceGroupTitle({title:$r('app.string.compaction_settings_model_group')})
    if(!auxiliaryModels(this.state.providers).length){
      Text(){Span($r('app.string.compaction_settings_model'));Span(' · ');Span($r('app.string.eta_port_unavailable'))}
        .width('100%').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .padding({left:S.Dp32,right:S.Dp32,bottom:S.Dp8})
    }
    EtaPreferenceGroup({content:()=>{this.model();}})
    Text($r('app.string.compaction_settings_note')).width('100%').fontSize(F.Footnote1)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:S.Dp8})
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.compaction_settings_title'),blurEnabled:this.state.appearance.blurEnabled,
      content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
