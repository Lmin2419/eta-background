// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {ReasoningEffort} from '../../../core/eta/protocol/providerTypes';
import {auxiliaryModels} from '../../../core/pang/chat/conversationTitle';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../../eta/components/MiuixScaffoldPage';
import {EtaPreferenceDivider,EtaPreferenceGroup,EtaPreferenceGroupTitle} from '../../eta/components/EtaPreferenceStyle';
import {EtaArrowPreference} from '../../eta/components/EtaPreferenceRow';
import {EtaSwitchPreference} from '../../eta/components/EtaSelectionPreferences';
import {AuxiliaryModelPicker} from './ConversationTitleSettings';

@Component
export struct PangContextCompactionSettings {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private percentMenu:boolean=false;
  @State private turnsMenu:boolean=false;
  private available():boolean{return this.state.ready&&!this.state.busy&&!!this.controller?.ports.runtimePreferences;}
  private enabledBackground():boolean{return this.available()&&this.state.runtimePreferences.backgroundCompaction!==false;}
  private setAutomatic(enabled:boolean):void{
    const c=this.controller;if(!c?.ports.runtimePreferences)return;
    const snap=c.snapshot(),top=snap.linePages[snap.linePages.length-1];
    if(!snap.ready||snap.busy||top?.name!=='ContextCompactionSettings'||snap.runtimePreferences.autoCompactionEnabled===enabled)return;
    void c.updateRuntimePreferences({autoCompactionEnabled:enabled});
  }
  @Builder private switches(){
    EtaSwitchPreference({title:$r('app.string.settings_auto_compaction'),checked:this.state.runtimePreferences.autoCompactionEnabled,
      isEnabled:this.available(),onCheckedChange:(enabled:boolean)=>this.setAutomatic(enabled)})
    EtaPreferenceDivider({hasLeading:false})
    EtaSwitchPreference({title:$r('app.string.compaction_settings_background'),summary:$r('app.string.compaction_settings_background_summary'),
      checked:this.state.runtimePreferences.backgroundCompaction!==false,isEnabled:this.available(),
      onCheckedChange:(value:boolean)=>{void this.controller?.updateRuntimePreferences({backgroundCompaction:value});}})
  }
  @Builder private thresholds(){
    Menu(){
      ForEach([50,60,70],(percent:number)=>{
        MenuItem({content:String(percent)+'%'}).onClick(()=>{
          this.percentMenu=false;void this.controller?.updateRuntimePreferences({startPercent:percent});
        })
      },(percent:number)=>String(percent))
    }
  }
  @Builder private turns(){
    Menu(){
      ForEach([2,4,6],(count:number)=>{
        MenuItem({content:$r('app.string.compaction_settings_keep_turns',count)}).onClick(()=>{
          this.turnsMenu=false;void this.controller?.updateRuntimePreferences({keepRecentTurns:count});
        })
      },(count:number)=>String(count))
    }
  }
  @Builder private model(){
    AuxiliaryModelPicker({state:this.state,modelTitle:$r('app.string.compaction_settings_model'),customEffortOnly:true,
      modelKey:this.state.runtimePreferences.compactionModel||'',effort:this.state.runtimePreferences.compactionEffort??null,
      isEnabled:this.enabledBackground(),onChange:(key:string,effort:ReasoningEffort|null)=>{
        void this.controller?.updateRuntimePreferences({compactionModel:key,compactionEffort:effort});
      }})
    EtaPreferenceDivider({hasLeading:false})
    EtaArrowPreference({controlId:'compaction-start',title:$r('app.string.compaction_settings_start'),
      summary:String(this.state.runtimePreferences.startPercent??60)+'%',isEnabled:this.enabledBackground(),
      onAction:()=>{this.percentMenu=true;}}).bindMenu(this.percentMenu,this.thresholds,{onDisappear:()=>{this.percentMenu=false;}})
    EtaPreferenceDivider({hasLeading:false})
    EtaArrowPreference({controlId:'compaction-keep',title:$r('app.string.compaction_settings_keep'),
      summary:$r('app.string.compaction_settings_keep_turns',this.state.runtimePreferences.keepRecentTurns??4),
      isEnabled:this.enabledBackground(),onAction:()=>{this.turnsMenu=true;}}).bindMenu(this.turnsMenu,this.turns,{onDisappear:()=>{this.turnsMenu=false;}})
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
