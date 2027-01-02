// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/AssistantOverlaySettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { usesMeasuredSheet } from '../../../core/pang/shell/sheetViewport';
import { FoundationController,ShellState,emptyShellState } from '../../../core/foundation/controller';
import { AssistantChoice49, assistantChoice49, assistantModelPatch } from '../../../core/pang/shell/assistantOverlay49';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceGroup, EtaPreferenceGroupTitle, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaDropdownItem, EtaDropdownPreference } from '../../eta/components/EtaDropdownPreference';
import { SubagentModelPickerContent } from '../chat/SubagentModelPickerContent';
import { PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct AssistantOverlaySettings49 {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private sheet:boolean=false;
  @Consume('pangViewportVp') private windowWidth:number=0;
  @State private pickerHeight:number=0;
  @State private selectionFailed:boolean=false;
  private selection():AssistantChoice49{
    return assistantChoice49(this.state.providers,this.state.selectedProviderId,this.state.runtimePreferences);
  }
  private modelSummary():ResourceStr{
    const choice=this.selection();
    if(choice.customName)return choice.customName;
    return choice.primaryName?$r('app.string.assistant_overlay_settings_follow_primary_with_name',choice.primaryName):
      $r('app.string.assistant_overlay_settings_follow_primary_hint');
  }
  private select(key:string):void{
    this.sheet=false;
    if(this.state.busy)return;
    try{
      const change=assistantModelPatch(this.state.providers,this.state.selectedProviderId,
        this.state.runtimePreferences,key);
      this.selectionFailed=false;
      void this.controller?.updateRuntimePreferences(change);
    }catch(_){this.selectionFailed=true;this.controller?.log('app','assistant.model','unavailable');}
  }
  private label(effort:ReasoningEffort|null):Resource{
    switch(effort){
      case null:return $r('app.string.assistant_overlay_settings_reasoning_follow_default');
      case 'off':return $r('app.string.pang_reasoning_off');
      case 'default':return $r('app.string.conversation_title_settings_reasoning_provider_default');
      case 'minimal':return $r('app.string.pang_reasoning_minimal');
      case 'low':return $r('app.string.pang_reasoning_low');
      case 'medium':return $r('app.string.pang_reasoning_medium');
      case 'high':return $r('app.string.pang_reasoning_high');
      case 'xhigh':return $r('app.string.pang_reasoning_xhigh');
      case 'max':return $r('app.string.pang_reasoning_max');
    }
  }
  private items():EtaDropdownItem[]{
    const list:EtaDropdownItem[]=[new EtaDropdownItem('follow',this.label(null))];
    this.selection().choices.forEach((e:ReasoningEffort)=>{list.push(new EtaDropdownItem(e,this.label(e)));});
    return list;
  }
  private current():number{
    const selection=this.selection();
    return selection.effort?selection.choices.indexOf(selection.effort)+1:0;
  }
  private setEffort(index:number):void{
    if(this.state.busy)return;
    const choice=this.selection().choices[index-1];
    if(index===0||choice)void this.controller?.updateRuntimePreferences({assistantEffort:index===0?null:choice});
  }
  @Builder private picker(){
    Column(){
      Text($r('app.string.assistant_overlay_settings_model')).fontSize(T.Body).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).padding(16)
      SubagentModelPickerContent({sheetHeight:usesMeasuredSheet(this.windowWidth)?this.pickerHeight:0,
        profiles:this.state.providers,modelKey:this.selection().customKey,
        primaryProvider:this.state.selectedProviderId,primaryModel:this.selection().primaryName,
        inheritLabel:$r('app.string.assistant_overlay_settings_follow_primary'),
        onSelect:(key:string,profile:string,model:string)=>this.select(key)})
    }.width('100%')
  }
  @Builder private modelTitle(){
    Column({space:7}){
      Text($r('app.string.assistant_overlay_settings_model')).width('100%').fontSize(16).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.miuix_on_background'))
      Text(this.modelSummary()).width('100%').fontSize(14).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      if(this.selectionFailed||this.selection().unavailable){
        Text($r('app.string.assistant_model_unavailable')).width('100%').fontSize(14)
          .fontColor($r('app.color.miuix_error')).id('assistant-model-unavailable')
      }
    }.width('100%')
  }
  @Builder private arrow(){
    Image($r('app.media.ic_miuix_basic_arrow_right')).width(8).height(14).offset({x:1,y:-2.5}).matchTextDirection(true)
      .fillColor($r('app.color.eta_preference_arrow')).accessibilityLevel('no')
  }
  @Builder private rows(){
    Column(){
      EtaPreferenceRow({controlId:'assistant-model',hasCustomTitle:true,hasActions:true,
        titleAction:()=>{this.modelTitle();},endActions:()=>{this.arrow();},
        isEnabled:!this.state.busy,onAction:()=>{this.sheet=true;}})
      EtaPreferenceDivider({hasLeading:false})
      if(this.selection().choices.length>0){
        EtaDropdownPreference({controlId:'assistant-effort',title:$r('app.string.conversation_title_settings_reasoning_effort'),
          items:this.items(),selectedIndex:this.current(),isEnabled:!this.state.busy,
          onSelectedIndexChange:(index:number)=>this.setEffort(index)}).padding({right:4})
      }else{
        EtaPreferenceRow({controlId:'assistant-effort-unsupported',title:$r('app.string.conversation_title_settings_reasoning_effort'),
          summary:$r('app.string.conversation_title_settings_reasoning_unsupported'),isEnabled:false})
      }
    }.width('100%')
  }
  @Builder private content(){
    Column(){
      EtaPreferenceGroupTitle({title:$r('app.string.assistant_overlay_settings_group')}).margin({top:-2})
      EtaPreferenceGroup({content:()=>{this.rows();}})
      Text($r('app.string.assistant_overlay_settings_note')).fontSize(T.Footnote).lineHeight('16fp')
        .fontColor($r('app.color.pang_text_secondary')).width('100%').padding({left:32,right:32,top:13,bottom:8})
    }.width('100%').bindSheet($$this.sheet,this.picker,{
      height:usesMeasuredSheet(this.windowWidth)?SheetSize.LARGE:SheetSize.FIT_CONTENT,
      onHeightDidChange:(h:number)=>{this.pickerHeight=h;},showClose:false,
      dragBar:false,onDisappear:()=>{this.sheet=false;}})
  }
  build(){
    MiuixScaffoldPage({chevronBack:true,settingsInsets:true,title:$r('app.string.assistant_overlay_settings_title'),
      content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
