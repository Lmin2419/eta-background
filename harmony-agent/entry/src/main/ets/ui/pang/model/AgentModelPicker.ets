// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt,
// HomeConversationTopBar.kt and EtaEffortSlider.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { AgentModelOptionUi, AgentModelProviderGroupUi } from '../../../core/eta/modelPicker';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { pickerShowsSearch, pickerCapabilities, pickerEffortLevels, commitPickerEffort, SliderChoice, EffortSnapshot } from '../../../core/pang/model/modelPickerPresentation';
import { modelBrandResource } from '../../eta/components/ModelBrandResources';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { renderKey } from '../../../core/eta/renderKey';

@Component
export struct AgentModelPicker {
  private typedQuery:TypedText=new TypedText();
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  onManageModels:(()=>void)|undefined=undefined;
  private featureKey(model:AgentModelOptionUi):string{
    const features=pickerCapabilities(this.state.providers,model);
    return String(features.vision)+':'+String(features.reasoning)+':'+String(features.tools);
  }
  private selected(model:AgentModelOptionUi):boolean{return model.id===(this.state.pickerPending||this.state.picker.selectedModel?.id);}
  private manage():void {
    const owner=this.controller;
    if(!owner)return;
    const state=owner.snapshot();
    if(state.sheet!=='models'||state.busy||state.chat.active)return;
    if(this.onManageModels)this.onManageModels();
    else owner.navigate('providers');
  }
  @Builder private model(model:AgentModelOptionUi){
    AndroidModelPickerRow({model:model,selected:this.selected(model),
      vision:pickerCapabilities(this.state.providers,model).vision,
      reasoning:pickerCapabilities(this.state.providers,model).reasoning,
      tools:pickerCapabilities(this.state.providers,model).tools,
      isEnabled:!this.state.busy&&!this.state.chat.active&&!this.state.pickerPending,
      onSelect:()=>this.controller?.confirmPickerModel(model)})
  }
  build(){
    Column(){
      if(pickerShowsSearch(this.state.picker)){
        TextInput({text:this.typedQuery.show(this.state.modelQuery),placeholder:$r('app.string.ui_search_model_df5586')})
          .fontSize(F.Body1).onChange((query:string)=>this.controller?.searchModels(this.typedQuery.typed(query)))
          .margin({bottom:S.Dp8})
      }
      Scroll(){
        Column(){
          if(!this.state.modelQuery.trim()){AndroidPickerEffortCard({state:this.state,controller:this.controller})}
          ForEach(this.state.pickerGroups,(group:AgentModelProviderGroupUi)=>{
            if(this.state.pickerGroups.length>1){
              Text(group.providerName).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary')).width('100%')
                .padding({left:S.Dp12,top:S.Dp12,bottom:S.Dp4}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            }
            ForEach(group.models,(model:AgentModelOptionUi)=>{
              this.model(model)
            },(model:AgentModelOptionUi)=>renderKey(model.id,model.displayName+':'+this.featureKey(model)+':'+this.selected(model)))
          },(group:AgentModelProviderGroupUi)=>renderKey(group.providerId,group))
          Divider().color($r('app.color.eta_preference_divider')).margin({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
          Row(){
            Text($r('app.string.eta_manage_models_ellipsis')).fontSize(F.Headline1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
            Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp20).height(S.Dp20).fillColor($r('app.color.pang_text_primary'))
          }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp12,right:S.Dp12})
            .id('manage-models').enabled(!this.state.busy&&!this.state.chat.active)
            .onClick(()=>this.manage())
        }.width('100%')
      }.width('100%').layoutWeight(1).align(Alignment.Top).scrollBar(BarState.Auto)
    }.width('100%').height('100%').padding({left:S.Dp16,right:S.Dp16,bottom:S.Dp16})
  }
}

/** The Android ModelPickerRow presentation is shared with the real composer picker.
 * Only the caller decides which existing profile/model may be selected. */
@Component
export struct AndroidModelPickerRow {
  @Prop model:AgentModelOptionUi={id:'',providerId:'',providerName:'',providerSourceType:'custom',modelId:'',displayName:'',contextWindow:null};
  @Prop selected:boolean=false;
  @Prop isEnabled:boolean=false;
  @Prop rowId:string='';
  @Prop vision:boolean=false;
  @Prop reasoning:boolean=false;
  @Prop tools:boolean=false;
  onSelect:(()=>void)|undefined=undefined;
  @Builder private featureLabels(){
    Row({space:S.Dp4}){
      if(this.vision){
        Text($r('app.string.eta_vision')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(this.reasoning){
        if(this.vision){
          Text('·').fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary')).flexShrink(0)
        }
        Text($r('app.string.eta_reasoning')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(this.tools){
        if(this.vision||this.reasoning){
          Text('·').fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary')).flexShrink(0)
        }
        Text($r('app.string.eta_tools')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
    }.width('100%')
  }
  build(){
    Row({space:S.Dp12}){
      if(modelBrandResource(this.model.modelId,this.model.providerSourceType)!==null){
        Image(modelBrandResource(this.model.modelId,this.model.providerSourceType)!).width(S.Dp28).height(S.Dp28)
          .objectFit(ImageFit.Contain).borderRadius(S.Dp28).accessibilityLevel('no')
      }else{
        Stack(){
          Image($r('app.media.ic_rounded_dns')).width(S.Dp16).height(S.Dp16)
            .fillColor($r('app.color.pang_text_secondary'))
        }.width(S.Dp28).height(S.Dp28).borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityLevel('no')
      }
      Column(){
        Text(this.model.displayName).fontSize(F.Headline1).fontColor($r('app.color.pang_text_primary')).maxLines(2)
          .textOverflow({overflow:TextOverflow.Ellipsis})
        if(this.vision||this.reasoning||this.tools){this.featureLabels()}
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      if(this.selected){
        Image($r('app.media.ic_rounded_check')).width(S.Dp20).height(S.Dp20)
          .fillColor($r('app.color.pang_text_primary')).accessibilityText($r('app.string.ui_current_model_a0af8f'))
      }
    }.width('100%').constraintSize({minHeight:S.Dp56}).padding({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
      .backgroundColor(this.selected?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent')).borderRadius(S.Dp20)
      .enabled(this.isEnabled)
      .id(this.rowId||('model-picker-option-'+this.model.modelId)).accessibilitySelected(this.selected).onClick(()=>this.onSelect?.())
  }
}

/** Existing user-controlled conversation effort, shared by the production picker.
 * The same stale-conversation and supported-effort guards remain in effect. */
@Component
export struct AndroidPickerEffortCard {
  @Prop @Watch('sync') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private levels:SliderChoice[]=[];
  @State private selectedIndex:number=0;
  @State private draftIndex:number=0;
  @State private dragging:boolean=false;
  @State private saving:boolean=false;
  @State private locked:boolean=true;
  private opened:EffortSnapshot|undefined=undefined;
  aboutToAppear():void{this.sync();}
  aboutToDisappear():void{this.opened=undefined;this.dragging=false;}
  private effortSnapshot():EffortSnapshot {
    const s=this.controller?.snapshot()||this.state;
    const choices=this.controller?.reasoningChoices(s.chat.id);
    return {chatId:s.chat.id,profileId:s.chat.profileId,modelId:s.chat.model,
      locked:!choices||choices.locked||s.busy||s.chat.active||s.sheet!=='models',efforts:choices?.efforts||[]};
  }
  private sync():void {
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
  private label(value:SliderChoice):Resource {
    switch(value){
      case null:return $r('app.string.pang_reasoning_inherit');
      case 'off':return $r('app.string.eta_effort_off');
      case 'default':return $r('app.string.eta_effort_auto');
      case 'minimal':return $r('app.string.eta_effort_minimal');
      case 'low':return $r('app.string.eta_effort_low');
      case 'medium':return $r('app.string.eta_effort_medium');
      case 'high':return $r('app.string.eta_effort_high');
      case 'xhigh':return $r('app.string.eta_effort_xhigh');
      case 'max':return $r('app.string.eta_effort_max');
    }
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
  build(){
    Column(){
    if(this.levels.length>1){
      Column(){
        Row({space:S.Dp8}){
          Text($r('app.string.hig_reasoning')).fontSize(F.Headline1).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
          Text(this.label(this.levels[Math.max(0,Math.min(this.draftIndex,this.levels.length-1))]))
            .fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.End).id('model41-picker-effort-value')
        }.width('100%')
        Slider({min:0,max:this.levels.length-1,value:this.draftIndex,step:1,style:SliderStyle.OutSet})
          .width('100%').selectedColor($r('app.color.pang_text_primary')).showSteps(true).showTips(false)
          .enabled(!this.locked&&!this.saving).id('effort-slider').accessibilityText($r('app.string.hig_reasoning'))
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
          Text($r('app.string.eta_effort_faster')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary'))
          Text($r('app.string.eta_effort_deeper')).fontSize(F.Footnote1).fontColor($r('app.color.pang_text_tertiary'))
        }.width('100%').justifyContent(FlexAlign.SpaceBetween)
      }.width('100%').backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(S.Dp20).padding(S.Dp16)
        .margin({bottom:S.Dp8})
    }
    }.width('100%')
  }
}
