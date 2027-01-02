// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ConversationTitleSettingsScreen.kt
// @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { usesMeasuredSheet } from '../../../core/pang/shell/sheetViewport';
import {SubagentModelPickerContent} from './SubagentModelPickerContent';
import {settingText} from '../shell/SettingText';
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {AuxiliaryModel,auxiliaryModels} from '../../../core/pang/chat/conversationTitle';
import {foundationReasoningChoices} from '../../../core/eta/foundationReasoningConfig';
import {ReasoningEffort,REASONING_EFFORTS} from '../../../core/eta/protocol/providerTypes';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../../eta/components/MiuixScaffoldPage';
import {EtaPreferenceGroup,EtaPreferenceGroupTitle,EtaPreferenceDivider} from '../../eta/components/EtaPreferenceStyle';
import {EtaSwitchPreference} from '../../eta/components/EtaSelectionPreferences';
import {EtaDropdownItem,EtaOverlayDropdownPreference,dropdownTextScale} from '../../eta/components/EtaDropdownPreference';
import {EtaArrowPreference,EtaPreferenceRow} from '../../eta/components/EtaPreferenceRow';

@Component
export struct AuxiliaryModelPicker {
  @Prop state:ShellState=emptyShellState();
  @Prop modelTitle:ResourceStr='';
  @Prop customEffortOnly:boolean=false;
  @Prop modelKey:string='';
  @Prop effort:ReasoningEffort|null=null;
  @Prop isEnabled:boolean=false;
  onChange:(key:string,effort:ReasoningEffort|null)=>void=()=>{};
  @State private sheet:boolean=false;
  @Consume('pangViewportVp') private windowWidth:number=0;
  @State private pickerHeight:number=0;
  private choices():AuxiliaryModel[]{return auxiliaryModels(this.state.providers);}
  private selected():AuxiliaryModel|undefined{return this.choices().find(m=>m.key===this.modelKey);}
  private primaryName():string{return this.state.picker.selectedModel?.displayName.trim()||this.state.chat.model;}
  private follow():Resource{
    const name=this.primaryName();
    return name?$r('app.string.conversation_title_settings_follow_conversation_with_name',name):
      $r('app.string.conversation_title_settings_follow_conversation');
  }
  private modelSummary():ResourceStr{
    const chosen=this.selected();
    if(!chosen&&this.customEffortOnly)return $r('app.string.compaction_settings_follow_conversation');
    if(!chosen)return this.follow();
    const name=chosen.profile.metadata?.find(m=>m.id===chosen.model)?.name?.trim()||chosen.model;
    return chosen.provider+' / '+name;
  }
  private options(key:string):ReasoningEffort[]{
    const choices=this.choices();
    const chosen=choices.find(m=>m.key===key)||choices.find(m=>m.profile.id===this.state.chat.profileId&&m.model===this.state.chat.model);
    const efforts=chosen?foundationReasoningChoices(chosen.profile,chosen.model):[];
    return REASONING_EFFORTS.filter(value=>efforts.includes(value));
  }
  private label(effort:ReasoningEffort|null):Resource{
    switch(effort){
      case null:return $r('app.string.conversation_title_settings_reasoning_auto_minimal');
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
  private effortItems():EtaDropdownItem[]{
    const items:EtaDropdownItem[]=[new EtaDropdownItem('auto',this.label(null))];
    for(const value of this.options(this.modelKey))items.push(new EtaDropdownItem(value,this.label(value)));
    return items;
  }
  private effortIndex():number{
    return this.effort?this.options(this.modelKey).indexOf(this.effort)+1:0;
  }
  private choose(key:string):void{
    if(!this.sheet)return;
    this.sheet=false;
    if(!this.isEnabled||key&&!this.choices().some(item=>item.key===key))return;
    const keep=!this.customEffortOnly&&this.effort&&this.options(key).includes(this.effort);
    this.onChange(key,keep?this.effort:null);
  }
  private canSetEffort():boolean{
    return this.isEnabled&&(!this.customEffortOnly||!!this.selected())&&this.options(this.modelKey).length>0;
  }
  private setEffort(index:number):void{
    if(!this.canSetEffort())return;
    const options=this.options(this.modelKey);
    if(!Number.isInteger(index)||index<0||index>options.length)return;
    this.onChange(this.modelKey,index===0?null:options[index-1]);
  }
  @Builder private picker(){
    Column(){
      Text(this.modelTitle).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).padding(S.Dp16)
      SubagentModelPickerContent({sheetHeight:usesMeasuredSheet(this.windowWidth)?this.pickerHeight:0,
        profiles:this.state.providers,modelKey:this.modelKey,primaryModel:this.primaryName(),
        primaryProvider:this.state.chat.provider,inheritLabel:this.customEffortOnly?
          $r('app.string.compaction_settings_follow_conversation'):$r('app.string.conversation_title_settings_follow_conversation'),
        onSelect:(key:string)=>this.choose(key)})
    }.width('100%')
  }
  build(){
    Column(){
      EtaArrowPreference({controlId:'aux-model',title:this.modelTitle,summary:this.modelSummary(),
        isEnabled:this.isEnabled,onAction:()=>{this.sheet=true;}})
        .accessibilityDescription(!this.customEffortOnly&&!this.primaryName()&&!this.selected()?
          settingText(this.getUIContext(),'conversation_title_settings_follow_conversation_hint'):'')
        .bindSheet($$this.sheet,this.picker,{
          height:usesMeasuredSheet(this.windowWidth)?SheetSize.LARGE:SheetSize.FIT_CONTENT,
          onHeightDidChange:(h:number)=>{this.pickerHeight=h;},showClose:false,backgroundColor:$r('app.color.miuix_surface')})
      EtaPreferenceDivider({hasLeading:false})
      if(this.customEffortOnly||this.options(this.modelKey).length>0){
        EtaOverlayDropdownPreference({controlId:'aux-effort',settingsScale:dropdownTextScale(this.getUIContext()),reserveChoiceSpace:true,
          title:$r('app.string.conversation_title_settings_reasoning_effort'),
          items:this.effortItems(),selectedIndex:this.effortIndex(),isEnabled:this.canSetEffort(),
          onSelectedIndexChange:(index:number)=>this.setEffort(index)})
      }else{
        EtaPreferenceRow({controlId:'aux-effort',title:$r('app.string.conversation_title_settings_reasoning_effort'),
          summary:$r('app.string.conversation_title_settings_reasoning_unsupported'),isEnabled:false})
      }
    }.width('100%')
  }
}

@Component
export struct ConversationTitleSettings {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  private available():boolean{return this.state.ready&&!this.state.busy&&!!this.controller?.ports.runtimePreferences;}
  @Builder private preferences(){
    EtaSwitchPreference({controlId:'title-generation-enabled',title:$r('app.string.conversation_title_settings_enabled'),
      checked:this.state.runtimePreferences.titleEnabled!==false,isEnabled:this.available(),
      onCheckedChange:(value:boolean)=>{void this.controller?.updateRuntimePreferences({titleEnabled:value});}})
    EtaPreferenceDivider({hasLeading:false})
    AuxiliaryModelPicker({state:this.state,modelTitle:$r('app.string.conversation_title_settings_model'),
      modelKey:this.state.runtimePreferences.titleModel||'',effort:this.state.runtimePreferences.titleEffort??null,
      isEnabled:this.available()&&this.state.runtimePreferences.titleEnabled!==false,
      onChange:(key:string,effort:ReasoningEffort|null)=>{void this.controller?.updateRuntimePreferences({titleModel:key,titleEffort:effort});}})
  }
  @Builder private content(){
    EtaPreferenceGroupTitle({title:$r('app.string.conversation_title_settings_group')})
    EtaPreferenceGroup({content:()=>{this.preferences();}})
    Text($r('app.string.conversation_title_settings_note')).width('100%').fontSize(F.Footnote1)
      .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:S.Dp32,right:S.Dp32,top:S.Dp8,bottom:S.Dp8})
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.conversation_title_settings_title'),
      blurEnabled:this.state.appearance.blurEnabled,content:()=>{this.content();},onBack:()=>{this.controller?.back();}})
  }
}
