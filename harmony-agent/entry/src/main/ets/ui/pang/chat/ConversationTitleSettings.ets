// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ConversationTitleSettingsScreen.kt
// @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {AuxiliaryModel,auxiliaryModels} from '../../../core/pang/chat/conversationTitle';
import {foundationReasoningChoices} from '../../../core/eta/foundationReasoningConfig';
import {ReasoningEffort} from '../../../core/eta/protocol/providerTypes';
import {EtaComponentSizes as S,MiuixFontSizes as F} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../../eta/components/MiuixScaffoldPage';
import {EtaPreferenceGroup,EtaPreferenceGroupTitle,EtaPreferenceDivider} from '../../eta/components/EtaPreferenceStyle';
import {EtaSwitchPreference,EtaRadioButtonPreference} from '../../eta/components/EtaSelectionPreferences';
import {EtaArrowPreference} from '../../eta/components/EtaPreferenceRow';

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
  @State private menu:boolean=false;
  private choices():AuxiliaryModel[]{return auxiliaryModels(this.state.providers);}
  private selected():AuxiliaryModel|undefined{return this.choices().find(m=>m.key===this.modelKey);}
  private follow():Resource{
    return this.state.chat.model?$r('app.string.conversation_title_settings_follow_conversation_with_name',this.state.chat.model):
      $r('app.string.conversation_title_settings_follow_conversation_hint');
  }
  private modelSummary():ResourceStr{
    const chosen=this.selected();
    if(!chosen&&this.customEffortOnly)return $r('app.string.compaction_settings_follow_conversation');
    return chosen?chosen.provider+' / '+chosen.model:this.follow();
  }
  private options(key:string):ReasoningEffort[]{
    const choices=this.choices();
    const chosen=choices.find(m=>m.key===key)||choices.find(m=>m.profile.id===this.state.chat.profileId&&m.model===this.state.chat.model);
    return chosen?foundationReasoningChoices(chosen.profile,chosen.model):[];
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
  private effortSummary():Resource{
    const options=this.options(this.modelKey);
    if(!options.length)return $r('app.string.conversation_title_settings_reasoning_unsupported');
    return this.label(this.effort&&options.includes(this.effort)?this.effort:null);
  }
  private choose(key:string):void{
    this.sheet=false;
    if(this.isEnabled)this.onChange(key,!this.customEffortOnly&&this.effort&&this.options(key).includes(this.effort)?this.effort:null);
  }
  private setEffort(value:ReasoningEffort|null):void{
    this.menu=false;
    if(this.isEnabled)this.onChange(this.modelKey,value);
  }
  @Builder private picker(){
    Column(){
      Text(this.modelTitle).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).padding(S.Dp16)
      Scroll(){Column(){
        EtaRadioButtonPreference({title:$r('app.string.conversation_title_settings_follow_conversation'),summary:this.follow(),
          selected:!this.selected(),onAction:()=>this.choose('')})
        ForEach(this.choices(),(item:AuxiliaryModel)=>{
          EtaRadioButtonPreference({title:item.model,summary:item.provider,selected:item.key===this.modelKey,onAction:()=>this.choose(item.key)})
        },(item:AuxiliaryModel)=>JSON.stringify([item.key,item.provider,this.modelKey]))
      }.width('100%').padding({bottom:S.Dp24})}.width('100%').layoutWeight(1).align(Alignment.Top)
    }.width('100%').height('100%')
  }
  @Builder private efforts(){
    Menu(){
      MenuItem({content:this.label(null)}).onClick(()=>this.setEffort(null))
      ForEach(this.options(this.modelKey),(value:ReasoningEffort)=>{
        MenuItem({content:this.label(value)}).onClick(()=>this.setEffort(value))
      },(value:ReasoningEffort)=>value)
    }
  }
  build(){
    Column(){
      EtaArrowPreference({controlId:'aux-model',title:this.modelTitle,summary:this.modelSummary(),
        isEnabled:this.isEnabled,onAction:()=>{this.sheet=true;}})
        .bindSheet($$this.sheet,this.picker,{height:'78%',showClose:false,backgroundColor:$r('app.color.miuix_surface')})
      EtaPreferenceDivider({hasLeading:false})
      EtaArrowPreference({controlId:'aux-effort',title:$r('app.string.conversation_title_settings_reasoning_effort'),
        summary:this.effortSummary(),isEnabled:this.isEnabled&&(!this.customEffortOnly||!!this.selected())&&this.options(this.modelKey).length>0,onAction:()=>{this.menu=true;}})
        .bindMenu(this.menu,this.efforts,{onDisappear:()=>{this.menu=false;}})
    }.width('100%')
  }
}

@Component
export struct ConversationTitleSettings {
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  private available():boolean{return this.state.ready&&!this.state.busy&&!!this.controller?.ports.runtimePreferences;}
  @Builder private preferences(){
    EtaSwitchPreference({title:$r('app.string.conversation_title_settings_enabled'),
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
