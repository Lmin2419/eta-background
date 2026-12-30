// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt,
// HomeConversationTopBar.kt and EtaEffortSlider.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { conversationSize } from '../chat/ConversationSize';
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { EtaChoiceChip } from '../../eta/components/EtaSmallComponents';
import { AgentModelOptionUi, AgentModelProviderGroupUi } from '../../../core/eta/modelPicker';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { pickerShowsSearch, pickerCapabilities, pickerEffortLevels, commitPickerEffort, SliderChoice, EffortSnapshot } from '../../../core/pang/model/modelPickerPresentation';
import { modelBrandResource } from '../../eta/components/ModelBrandResources';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { renderKey } from '../../../core/eta/renderKey';

import { ModelPreset, PresetTarget } from '../../../core/pang/model/modelPresets';
import { reasoningEffortName, reasoningEffortLevel } from './ReasoningLabels';
import { PresetNameDialog } from './ModelPresetsScreen';
import { EtaListDataSource } from '../../eta/components/EtaListDataSource';

class PickerEntry {
  key: string;
  title: string;
  model: AgentModelOptionUi | null;
  constructor(key:string,title:string,model:AgentModelOptionUi|null=null) {this.key=key;this.title=title;this.model=model;}
}
@Component
export struct AgentModelPicker {
  @State private searchFocused:boolean=false;
  // HomeConversationTopBar.ModelPanel uses the intrinsic body height.
  // In a standalone picker the containing view still owns the height.
  @Prop fitSheet:boolean=false;
  private typedQuery:TypedText=new TypedText();
  @Prop @Watch('sync') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  onManageModels:(()=>void)|undefined=undefined;
  @State private levels:SliderChoice[]=[];
  @State private selectedIndex:number=0;
  @State private draftIndex:number=0;
  @State private dragging:boolean=false;
  @State private saving:boolean=false;
  @State private locked:boolean=true;
  private opened:EffortSnapshot|undefined=undefined;
  private scroller: Scroller = new Scroller();
  private queryKey: string = '';
  private dataSource: EtaListDataSource<PickerEntry> = new EtaListDataSource<PickerEntry>();
  private entriesKey: string = '';
  private dialog?:CustomDialogController;
  private dialogSerial:number=0;
  @State private dialogFailed:boolean=false;
  @State private presets:ModelPreset[]=[];
  @State private presetsLoaded:boolean=false;
  @State private presetReadFailed:boolean=false;
  @State private autoReadFailed:boolean=false;
  private presetSession=false;
  private presetGeneration=0;
  private syncPresets():void{
    if(this.state.sheet!=='models'){
      this.autoReadFailed=false;
      if(this.presetSession){this.closePresetDialog();this.presetGeneration++;this.presetSession=false;this.presets=[];this.presetsLoaded=false;this.presetReadFailed=false;}
      return;
    }
    if(this.presetSession)return;
    this.presetSession=true;const token=++this.presetGeneration;
    void this.loadPresets(token);
  }
  private retryPresets():void{
    if(this.presetSession&&this.presetReadFailed&&this.state.sheet==='models'){
      void this.loadPresets(++this.presetGeneration);
    }
  }
  private async loadPresets(token:number):Promise<void>{
    this.presetsLoaded=false;this.presetReadFailed=false;
    try{
      const result=await this.controller?.ports.modelPresets?.list()||[];
      if(token!==this.presetGeneration||this.state.sheet!=='models')return;
      this.presets=result;this.presetsLoaded=true;
      if(result.length>0)try{this.scroller.scrollEdge(Edge.Top);}catch(_){}
    }catch(_){
      if(token!==this.presetGeneration||this.state.sheet!=='models')return;
      this.presetReadFailed=true;
      this.controller?.log('storage','preset.read','unavailable');
    }
  }
  private refreshEntries(): void {
    const entries: PickerEntry[]=[];
    for(const group of this.state.pickerGroups) {
      if(this.state.pickerGroups.length>1)entries.push(new PickerEntry('header:'+group.providerId,group.providerName));
      for(const model of group.models)entries.push(new PickerEntry('model:'+model.id,'',model));
    }
    const key=JSON.stringify(entries);
    if(key!==this.entriesKey) {this.entriesKey=key;this.dataSource.replace(entries);}
    const queryKey=JSON.stringify([this.state.modelQuery,this.state.pickerFilter]);
    if(this.queryKey!==queryKey){
      this.queryKey=queryKey;try{this.scroller.scrollEdge(Edge.Top);}catch(_){}
    }
  }
  private presetOption(preset:ModelPreset):AgentModelOptionUi|null{return this.controller?.localPresetModel(preset,this.state.picker)||null;}
  private presetSelected(preset:ModelPreset):boolean{
    return this.presetOption(preset)!==null&&this.state.chat.profileId===preset.profileId&&this.state.chat.model===preset.modelId&&
      this.controller?.reasoningChoices(this.state.chat.id).override===preset.effort;
  }
  private presetEnabled(preset:ModelPreset):boolean{
    return !!this.controller&&!this.state.busy&&!this.saving&&!this.state.pickerPending&&(!this.state.chat.active||!!this.state.chat.nextTurnPreset)&&!this.state.chat.messageEdit&&
      this.state.chat.queuedMessages.length===0&&this.presetOption(preset)!==null;
  }
  private presetKey(preset:ModelPreset,index:number):string{
    return renderKey(preset.id,[this.state.chat.id,index,preset.name,preset.effort,this.presetOption(preset)?.displayName||'',this.presetEnabled(preset),this.presetSelected(preset)]);
  }
  @Builder private presetRow(preset:ModelPreset,index:number,conversationId:string){
    Row({space:S.Dp8}){
      Column({space:S.Dp2}){
        Text(preset.name).fontSize(F.Headline1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
          .fontColor(this.presetSelected(preset)?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
        Row({space:S.Dp4}){
          Text(this.presetOption(preset)?.displayName||$r('app.string.model_presets_unavailable')).fontSize(F.Footnote1)
            .fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
          Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)
          Text(reasoningEffortLevel(preset.effort)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
        }.width('100%')
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(this.presetSelected(preset)){
        Image($r('app.media.ic_rounded_check')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.miuix_primary'))
          .accessibilityText($r('app.string.ui_current_model_a0af8f'))
      }
    }.width('100%').padding({left:S.Dp12,right:S.Dp12,top:S.Dp11,bottom:S.Dp11}).constraintSize({minHeight:S.Dp44})
      .enabled(this.presetEnabled(preset)).accessibilitySelected(this.presetSelected(preset)).id('model-preset-picker-row-'+index)
      .onClick(()=>{void this.controller?.applyLocalModelPreset(conversationId,preset);})
  }

  private currentTarget():PresetTarget|null{
    const owner=this.controller;if(!owner?.ports.modelPresets||!this.presetsLoaded)return null;
    const s=owner.snapshot(),chat=s.chat;
    if(!s.ready||s.busy||s.pickerPending||chat.active||chat.queuedMessages.length||chat.messageEdit||s.sheet!=='models')return null;
    const choice=owner.reasoningChoices(chat.id);if(choice.locked)return null;
    const target:PresetTarget={profileId:chat.profileId,modelId:chat.model,effort:choice.override};
    return owner.localPresetModel(target,s.picker)?target:null;
  }
  private async addPreset(name:string,target:PresetTarget,chatId:string,token:number):Promise<boolean>{
    const owner=this.controller,store=owner?.ports.modelPresets;
    if(!owner||!store||this.saving)return false;
    const matches=():boolean=>{
      const next=this.currentTarget();
      return token===this.presetGeneration&&owner.snapshot().chat.id===chatId&&!!next&&
        next.profileId===target.profileId&&next.modelId===target.modelId&&next.effort===target.effort;
    };
    if(!matches())return false;
    this.saving=true;
    try{
      const result=await store.add(name,target,matches);
      if(token!==this.presetGeneration)return false;
      this.presets=result;
      try{this.scroller.scrollEdge(Edge.Top);}catch(_){}
      // A native toast failure must not turn a committed save into a retry.
      try{this.getUIContext().getPromptAction().showToast({message:$r('app.string.model_presets_saved',name.trim())});}
      catch(_){owner.log('app','preset.notice','unavailable');}
      return true;
    }finally{this.saving=false;}
  }
  private releasePresetDialog(serial:number):void{
    if(serial!==this.dialogSerial)return;
    this.dialogSerial++;
    this.dialog=undefined;
  }
  private closePresetDialog():void{
    const current=this.dialog;
    this.releasePresetDialog(this.dialogSerial);
    this.dialogFailed=false;
    current?.close();
  }
  private openName():void{
    if(this.dialog||this.saving||!this.presetsLoaded||this.presetReadFailed)return;
    const target=this.currentTarget();if(!target)return;
    const chatId=this.state.chat.id,token=this.presetGeneration,serial=++this.dialogSerial;
    this.dialogFailed=false;
    try{
      this.dialog=new CustomDialogController({builder:PresetNameDialog({title:$r('app.string.model_presets_save_title'),
        initial:this.state.picker.selectedModel?.displayName||target.modelId,
        targetModel:this.state.picker.selectedModel?.displayName||target.modelId,
        targetEffort:target.effort===null?'':reasoningEffortLevel(target.effort),
        onSave:(name:string)=>serial===this.dialogSerial?this.addPreset(name,target,chatId,token):Promise.resolve(false)}),
        customStyle:true,onDidDisappear:()=>this.releasePresetDialog(serial)});
      this.dialog.open();
    }catch(_){
      if(serial!==this.dialogSerial)return;
      this.releasePresetDialog(serial);
      this.dialogFailed=true;
      this.controller?.log('ui','model.preset.picker.open');
    }
  }
  private async toggleAutoRead():Promise<void>{
    const owner=this.controller;if(!owner||this.saving)return;
    const state=owner.snapshot();
    if(state.sheet!=='models'||!state.voice.ready||!state.voice.preferences.synthesis)return;
    const generation=this.presetGeneration;
    this.saving=true;this.autoReadFailed=false;
    try{await owner.saveVoiceSettings({chatAutoSpeak:!state.voice.preferences.chatAutoSpeak});}
    catch(_){
      owner.log('storage','model.chatAutoSpeak.save');
      if(generation===this.presetGeneration&&owner.snapshot().sheet==='models')this.autoReadFailed=true;
    }finally{this.saving=false;}
  }
  aboutToAppear():void{this.sync();}
  aboutToDisappear():void{this.closePresetDialog();this.presetGeneration++;this.presetSession=false;this.opened=undefined;this.dragging=false;}
  private effortSnapshot():EffortSnapshot {
    const s=this.controller?.snapshot()||this.state;
    const choices=this.controller?.reasoningChoices(s.chat.id);
    return {chatId:s.chat.id,profileId:s.chat.profileId,modelId:s.chat.model,
      locked:!choices||choices.locked||s.busy||s.chat.active||!!s.pickerPending||s.sheet!=='models',efforts:choices?.efforts||[]};
  }
  private sync():void {
    this.refreshEntries();this.syncPresets();
    const current=this.effortSnapshot();
    const choices=this.controller?.reasoningChoices(current.chatId);
    this.levels=pickerEffortLevels(current.efforts);
    this.selectedIndex=Math.max(0,this.levels.indexOf(choices?.override??null));
    this.locked=current.locked;
    if(this.opened&&(this.locked||this.opened.chatId!==current.chatId||this.opened.profileId!==current.profileId||
      this.opened.modelId!==current.modelId||this.opened.efforts.join(':')!==current.efforts.join(':'))){
      this.dragging=false;this.opened=undefined;
    }
    if(!this.dragging)this.draftIndex=this.selectedIndex;
  }
  private async commit(index:number):Promise<void>{
    const owner=this.controller;
    const opened=this.opened;
    this.dragging=false;this.opened=undefined;
    if(!owner||!opened||this.saving){this.sync();return;}
    const current=this.effortSnapshot();
    const selected=commitPickerEffort(opened,current,index);
    if(selected===undefined||owner.reasoningChoices(current.chatId).override===selected){this.sync();return;}
    this.saving=true;
    try{await owner.setConversationReasoning(current.chatId,selected);}
    finally{this.saving=false;this.sync();}
  }
  private sheetText(base:number):string {
    return this.fitSheet?conversationSize(this.getUIContext(),base):base+'fp';
  }
  private displayedEffort():Resource{
    return reasoningEffortName(this.levels[Math.max(0,Math.min(this.draftIndex,this.levels.length-1))]);
  }
  @Builder private slider(){
    if(this.levels.length>1){
      Column(){
        Row({space:S.Dp8}){
          Text($r('app.string.hig_reasoning')).fontSize(this.sheetText(T.RowTitle)).lineHeight(this.sheetText(T.RowTitleLineHeight)).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          Text(this.displayedEffort())
            .fontSize(this.sheetText(T.Subhead)).lineHeight(this.sheetText(T.SubheadLineHeight)).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.End).id('model41-picker-effort-value')
        }.width('100%')
        Slider({min:0,max:this.levels.length-1,value:this.draftIndex,step:1,style:SliderStyle.OutSet})
          .width('100%').height(this.fitSheet?S.Dp44:S.Dp40)
          .blockSize({width:this.fitSheet?S.Dp26:S.Dp16,height:this.fitSheet?S.Dp26:S.Dp16})
          .stepSize(this.fitSheet?S.Dp8:S.Dp4).trackThickness(S.Dp4)
          .selectedColor($r('app.color.pang_text_primary')).showSteps(true).showTips(false)
          .enabled(!this.locked&&!this.saving).id('effort-slider').accessibilityText($r('app.string.hig_reasoning'))
          .accessibilityDescription(this.displayedEffort())
          .onChange((value:number,mode:SliderChangeMode)=>{
            if(this.locked||this.saving)return;
            if(mode===SliderChangeMode.Begin){
              this.opened=this.effortSnapshot();this.dragging=true;
            }
            if(mode===SliderChangeMode.Moving&&this.dragging&&this.draftIndex!==value){
              this.draftIndex=value;EtaHaptics.perform(EtaHaptic.TextHandleMove);
            }
            if(mode===SliderChangeMode.Click){
              this.opened=this.effortSnapshot();void this.commit(value);
            }else if(mode===SliderChangeMode.End){
              void this.commit(value);
            }
          })
        Row(){
          Text($r('app.string.eta_effort_faster')).fontSize(this.sheetText(T.Caption)).lineHeight(this.sheetText(T.CaptionLineHeight)).fontColor($r('app.color.pang_text_tertiary'))
          Text($r('app.string.eta_effort_deeper')).fontSize(this.sheetText(T.Caption)).lineHeight(this.sheetText(T.CaptionLineHeight)).fontColor($r('app.color.pang_text_tertiary'))
        }.width('100%').justifyContent(FlexAlign.SpaceBetween)
      }.width('100%').backgroundColor(this.fitSheet?$r('app.color.pang_control_fill'):$r('app.color.pang_surface_sunken'))
        .borderRadius(S.Dp20).padding({left:S.Dp16,right:S.Dp16,top:this.fitSheet?S.Dp14:S.Dp16,bottom:this.fitSheet?S.Dp12:S.Dp16})
        .margin({bottom:S.Dp8})
    }
  }
  private featureKey(model:AgentModelOptionUi):string{
    const features=pickerCapabilities(this.state.providers,model);
    return String(features.vision)+':'+String(features.reasoning)+':'+String(features.tools);
  }
  private hasFeatures(model:AgentModelOptionUi):boolean{
    const value=pickerCapabilities(this.state.providers,model);
    return value.vision||value.reasoning||value.tools;
  }
  @Builder private featureLabels(model:AgentModelOptionUi){
    Row({space:S.Dp4}){
      if(pickerCapabilities(this.state.providers,model).vision){
        Text($r('app.string.eta_vision')).fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(pickerCapabilities(this.state.providers,model).reasoning){
        if(pickerCapabilities(this.state.providers,model).vision){
          Text('·').fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary')).flexShrink(0)
        }
        Text($r('app.string.eta_reasoning')).fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(pickerCapabilities(this.state.providers,model).tools){
        if(pickerCapabilities(this.state.providers,model).vision||pickerCapabilities(this.state.providers,model).reasoning){
          Text('·').fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary')).flexShrink(0)
        }
        Text($r('app.string.eta_tools')).fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
    }.width('100%')
  }
  private selected(model:AgentModelOptionUi):boolean{return model.id===(this.state.pickerPending||this.state.picker.selectedModel?.id);}
  private manage():void {
    const owner=this.controller;
    if(!owner)return;
    const state=owner.snapshot();
    if(state.sheet!=='models'||state.busy||state.chat.active||this.saving)return;
    if(this.onManageModels)this.onManageModels();
    else owner.navigate('providers');
  }
  @Builder private model(model:AgentModelOptionUi){
    Row({space:S.Dp12}){
      if(modelBrandResource(model.modelId,model.providerSourceType)!==null){
        Image(modelBrandResource(model.modelId,model.providerSourceType)!).width(S.Dp28).height(S.Dp28)
          .objectFit(ImageFit.Contain).borderRadius(S.Dp28).accessibilityLevel('no')
      }else{
        Stack(){
          Image($r('app.media.ic_rounded_dns')).width(S.Dp16).height(S.Dp16)
            .fillColor($r('app.color.pang_text_secondary'))
        }.width(S.Dp28).height(S.Dp28).borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityLevel('no')
      }
      Column(){
        Text(model.displayName).fontSize(this.sheetText(F.Headline1)).fontColor($r('app.color.pang_text_primary')).maxLines(2)
          .textOverflow({overflow:TextOverflow.Ellipsis})
        if(this.hasFeatures(model)){this.featureLabels(model)}
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(this.selected(model)){
        Image($r('app.media.ic_rounded_check')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_primary')).accessibilityText($r('app.string.ui_current_model_a0af8f'))
      }
    }.width('100%').constraintSize({minHeight:S.Dp56}).padding({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
      .backgroundColor(this.selected(model)?(this.fitSheet?$r('app.color.pang_control_fill'):$r('app.color.pang_surface_sunken')):$r('app.color.eta_transparent')).borderRadius(S.Dp20)
      .enabled(!this.state.busy&&(!this.state.chat.active||!!this.state.chat.nextTurnModel)&&!this.state.pickerPending&&!this.saving)
      .id('model-picker-option-'+model.modelId).accessibilitySelected(this.selected(model)).onClick(()=>this.controller?.confirmPickerModel(model))
  }
  build(){
    Column(){
      if(pickerShowsSearch(this.state.picker)){
        TextInput({text:this.typedQuery.show(this.state.modelQuery),placeholder:$r('app.string.ui_search_model_df5586')})
          .fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
          .backgroundColor($r('app.color.pang_surface_sunken')).caretColor($r('app.color.pang_accent'))
          .constraintSize({minHeight:S.Dp48})
          .border({width:1,color:this.searchFocused?$r('app.color.pang_accent'):$r('app.color.eta_transparent'),radius:S.Dp24})
          .onFocus(()=>{this.searchFocused=true;}).onBlur(()=>{this.searchFocused=false;})
          .id('model-picker-search').accessibilityText($r('app.string.ui_search_model_df5586'))
          .onChange((query:string)=>this.controller?.searchModels(this.typedQuery.typed(query)))
          .margin({bottom:S.Dp8})
        if(this.state.picker.providerGroups.length>1){
          Scroll(){
            Row({space:S.Dp8}){
              EtaChoiceChip({text:$r('app.string.model_picker_filter_all'),selected:this.state.pickerFilter===null,
                onAction:()=>this.controller?.filterPickerProvider(null)})
              ForEach(this.state.picker.providerGroups.slice(),(group:AgentModelProviderGroupUi)=>{
                EtaChoiceChip({text:group.providerName,selected:this.state.pickerFilter===group.providerId,
                  onAction:()=>this.controller?.filterPickerProvider(group.providerId)})
                  .id('model-picker-filter-'+group.providerId)
              },(group:AgentModelProviderGroupUi)=>renderKey(group.providerId,group.providerName))
            }.padding({left:S.Dp12,right:S.Dp12})
          }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).margin({bottom:S.Dp6})
        }
      }
      List({scroller:this.scroller}){
        if(!this.state.modelQuery.trim()&&this.state.pickerFilter===null){
          if(this.levels.length>1){ListItem(){this.slider()}}
          ForEach(this.presets,(preset:ModelPreset,index:number)=>{
            ListItem(){this.presetRow(preset,index,this.state.chat.id)}
          },(preset:ModelPreset,index:number)=>this.presetKey(preset,index))
          if(this.controller?.ports.modelPresets){
            if(this.dialogFailed){
              ListItem(){
                Text($r('app.string.model_provider_confirm_unavailable')).id('model-picker-preset-window-error')
                  .fontSize(F.Body2).fontColor($r('app.color.miuix_error')).padding(S.Dp12)
              }
            }
            if(this.presetReadFailed){
              ListItem(){
                Row({space:S.Dp8}){
                  Text($r('app.string.model_presets_read_failed')).id('model-picker-presets-unavailable')
                    .fontSize(F.Body2).fontColor($r('app.color.miuix_error')).layoutWeight(1)
                  EtaTextButton({controlId:'model-picker-presets-retry',text:$r('app.string.action_retry'),onAction:()=>this.retryPresets()})
                }.width('100%').padding({left:S.Dp12,right:S.Dp12})
              }
            }
            ListItem(){
              Row(){
                Text($r('app.string.model_presets_save')).fontSize(this.sheetText(F.Headline1)).fontColor($r('app.color.pang_text_primary'))
              }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp12,right:S.Dp12})
                .enabled(this.presetsLoaded&&!this.saving&&!this.state.busy&&!this.state.pickerPending&&!this.state.chat.active&&
                  !this.state.chat.messageEdit&&this.state.chat.queuedMessages.length===0&&!!this.state.picker.selectedModel)
                .id('model-picker-save-preset').onClick(()=>this.openName())
            }
            ListItem(){Divider().color($r('app.color.eta_preference_divider')).margin({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})}
          }
        }
        if(!this.state.pickerGroups.length){
          ListItem(){Text($r('app.string.page_no_matching_model_found_ae7e96')).fontSize(this.sheetText(F.Body2))
            .fontColor($r('app.color.pang_text_tertiary')).width('100%').textAlign(TextAlign.Center).padding(S.Dp20)}
        }
        LazyForEach(this.dataSource,(entry:PickerEntry)=>{
          ListItem(){
            if(entry.model!==null){this.model(entry.model)}
            else{
              Text(entry.title).fontSize(this.sheetText(F.Footnote1)).fontColor($r('app.color.pang_text_tertiary')).width('100%')
                .padding({left:S.Dp12,top:S.Dp12,bottom:S.Dp4}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            }
          }.id(entry.model===null?entry.key:'model-picker-option-'+entry.model.providerId+':'+entry.model.modelId)
        },(entry:PickerEntry)=>renderKey(entry.key,entry))
        ListItem(){Divider().color($r('app.color.eta_preference_divider'))
          .margin({left:S.Dp12,right:S.Dp12,top:this.fitSheet?S.Dp3:S.Dp8,bottom:this.fitSheet?S.Dp3:S.Dp8})}
        if(this.state.voice.ready&&this.state.voice.preferences.synthesis){
          ListItem(){
            Row(){
              Text($r('app.string.eta_auto_read')).fontSize(this.sheetText(F.Headline1)).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
              if(this.state.voice.preferences.chatAutoSpeak){
                Image($r('app.media.ic_rounded_check')).id('model-picker-auto-read-on').width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_primary'))
              }
            }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp12,right:S.Dp12})
              .accessibilitySelected(!!this.state.voice.preferences.chatAutoSpeak).enabled(!this.saving)
              .id('model-picker-auto-read').onClick(()=>{void this.toggleAutoRead();})
          }
          if(this.autoReadFailed){
            ListItem(){
              Text($r('app.string.model_chat_read_save_failed')).id('model-picker-auto-read-error').fontSize(this.sheetText(F.Body2))
                .fontColor($r('app.color.miuix_error')).padding({left:S.Dp12,right:S.Dp12})
            }
          }
        }
        ListItem(){
          Row(){
            Text($r('app.string.eta_manage_models_ellipsis')).fontSize(this.sheetText(F.Headline1)).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
            Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_primary'))
          }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp12,right:S.Dp12})
            .id('manage-models').enabled(!this.state.busy&&!this.state.chat.active&&!this.saving)
            .onClick(()=>this.manage())
        }
      }.id('model-preset-picker-list').width('100%').layoutWeight(this.fitSheet?0:1).scrollBar(BarState.Auto)
    }.width('100%').height(this.fitSheet?'auto':'100%')
      .padding({left:this.fitSheet?S.Dp24:S.Dp16,right:this.fitSheet?S.Dp24:S.Dp16,bottom:this.fitSheet?S.Dp22:S.Dp16})
  }
}
