// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentModelPicker.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { AgentModelOptionUi, AgentModelProviderGroupUi } from '../../../core/eta/modelPicker';
import { EtaComponentSizes as S, MiuixFontSizes as F, EtaChatDefaults as C, EtaModelPickerDefaults as M } from '../../../core/eta/tokens';
import { modelBrandResource } from './ModelBrandResources';
import { EtaListDataSource } from './EtaListDataSource';
import { EtaChoiceChip } from './EtaSmallComponents';
import { renderKey } from '../../../core/eta/renderKey';
// Preset section from HomeConversationTopBar.kt @ bc970716; idle selection only.
import { ModelPreset } from '../../../core/pang/model/modelPresets';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { localQuickPickerHeight } from '../../../core/pang/model/localPickerViewport';

@Component
export struct ModelBrandMark {
  @Prop modelId: string = '';
  @Prop sourceType: string = 'custom';
  build() {
    if (modelBrandResource(this.modelId,this.sourceType) !== null) {
      Image(modelBrandResource(this.modelId,this.sourceType)!).width(C.ActionIconSize).height(C.ActionIconSize)
        .objectFit(ImageFit.Contain).borderRadius(C.ActionIconSize).accessibilityLevel('no')
    } else {
      Stack() {
        Image($r('app.media.pang_native_dns')).width(C.ActionIconSize*M.FallbackIconFraction).height(C.ActionIconSize*M.FallbackIconFraction).fillColor($r('app.color.miuix_primary'))
      }.width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize).backgroundColor($r('app.color.miuix_primary_container')).accessibilityLevel('no')
    }
  }
}
class PickerEntry {
  key: string;
  title: string;
  model: AgentModelOptionUi | null;
  constructor(key:string,title:string,model:AgentModelOptionUi|null=null) {this.key=key;this.title=title;this.model=model;}
}
@Component
export struct AgentModelPickerContent {
  private typedQuery:TypedText=new TypedText();
  @Prop @Watch('queryChanged') state: ShellState = emptyShellState();
  @Prop isSheet: boolean = false;
  @Prop quickBaseVp:number=S.Dp40;
  @Prop quickAvailableVp:number=S.Dp40;
  controller: FoundationController | undefined = undefined;
  private scroller: Scroller = new Scroller();
  private queryKey: string = '';
  private dataSource: EtaListDataSource<PickerEntry> = new EtaListDataSource<PickerEntry>();
  private entriesKey: string = '';
  private selectedIndex: number = 0;
  @State private presets:ModelPreset[]=[];
  private presetSession=false;
  private presetGeneration=0;
  aboutToAppear(): void { this.refreshEntries(); this.queryKey=this.state.modelQuery+'\n'+this.state.pickerFilter; this.syncPresets(); }
  aboutToDisappear():void{this.presetGeneration++;this.presetSession=false;this.presets=[];}
  private syncPresets():void{
    if(this.state.sheet!=='models'){
      if(this.presetSession){this.presetGeneration++;this.presetSession=false;this.presets=[];}
      return;
    }
    if(this.presetSession)return;
    this.presetSession=true;const token=++this.presetGeneration;
    void this.loadPresets(token);
  }
  private async loadPresets(token:number):Promise<void>{
    try{
      const result=await this.controller?.ports.modelPresets?.list()||[];
      if(token!==this.presetGeneration||this.state.sheet!=='models')return;
      this.presets=result;
      if(result.length>0)try{this.scroller.scrollEdge(Edge.Top);}catch(_){}
    }catch(_){if(token===this.presetGeneration)this.presets=[];}
  }
  private refreshEntries(): void {
    const entries: PickerEntry[]=[];
    for(const group of this.state.pickerGroups) {
      if(this.isSheet?this.state.pickerFilter===null:this.state.picker.providerGroups.length>1)entries.push(new PickerEntry('header:'+group.providerId,group.providerName));
      for(const model of group.models)entries.push(new PickerEntry('model:'+model.id,'',model));
    }
    const key=JSON.stringify(entries);
    if(key!==this.entriesKey) {this.entriesKey=key;this.dataSource.replace(entries);}
    this.selectedIndex=Math.max(0,entries.findIndex(entry=>entry.model?.id===this.state.picker.selectedModel?.id)-2);
  }
  private queryChanged(): void {
    this.refreshEntries();this.syncPresets();
    const key=this.state.modelQuery+'\n'+this.state.pickerFilter;
    if(key!==this.queryKey) {this.queryKey=key;try {this.scroller.scrollEdge(Edge.Top);} catch (_) {}}
  }
  private showsPresets():boolean{return !this.state.modelQuery.trim()&&this.state.pickerFilter===null;}
  private quickHeight():number{
    const ui=this.getUIContext();
    return localQuickPickerHeight(this.quickBaseVp,this.quickAvailableVp,this.showsPresets()?this.presets.length:0,
      ui.px2vp(ui.fp2px(F.Body2)),ui.px2vp(ui.fp2px(F.Footnote1)));
  }
  private selected(model: AgentModelOptionUi): boolean { return model.id===(this.state.pickerPending||this.state.picker.selectedModel?.id); }
  private presetOption(preset:ModelPreset):AgentModelOptionUi|null{return this.controller?.localPresetModel(preset,this.state.picker)||null;}
  private presetSelected(preset:ModelPreset):boolean{
    return this.presetOption(preset)!==null&&this.state.chat.profileId===preset.profileId&&this.state.chat.model===preset.modelId&&
      this.controller?.reasoningChoices(this.state.chat.id).override===preset.effort;
  }
  private presetEnabled(preset:ModelPreset):boolean{
    return !!this.controller&&!this.state.busy&&!this.state.pickerPending&&!this.state.chat.active&&!this.state.chat.messageEdit&&
      this.state.chat.queuedMessages.length===0&&this.presetOption(preset)!==null;
  }
  private presetKey(preset:ModelPreset,index:number):string{
    return renderKey(preset.id,[this.state.chat.id,index,preset.name,preset.effort,this.presetOption(preset)?.displayName||'',this.presetEnabled(preset),this.presetSelected(preset)]);
  }
  private effortLabel(value:ReasoningEffort|null):Resource{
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
  @Builder private presetRow(preset:ModelPreset,index:number,conversationId:string){
    Row({space:S.Dp8}){
      Column({space:S.Dp2}){
        Text(preset.name).fontSize(this.isSheet?F.Body1:F.Body2).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
          .fontColor(this.presetSelected(preset)?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
        Row({space:S.Dp4}){
          Text(this.presetOption(preset)?.displayName||$r('app.string.model_presets_unavailable')).fontSize(F.Footnote1)
            .fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
          Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)
          Text(this.effortLabel(preset.effort)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)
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
  @Builder private featureLabels(model:AgentModelOptionUi) {
    Row({space:S.Dp4}){
      if(model.vision===true){
        Text($r('app.string.eta_vision')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(model.reasoning===true){
        if(model.vision===true){Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)}
        Text($r('app.string.eta_reasoning')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
      if(model.tools===true){
        if(model.vision===true||model.reasoning===true){Text('·').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)}
        Text($r('app.string.eta_tools')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }
    }.width('100%')
  }
  @Builder private modelRow(model: AgentModelOptionUi) {
    Column() { Row({space:S.Dp8}) {
      if(this.isSheet){
        Column({space:S.Dp2}){
          Text(model.displayName).fontSize(F.Body1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
            .fontColor(this.selected(model)?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
          if(model.vision===true||model.reasoning===true||model.tools===true){this.featureLabels(model)}
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      }else{
        Text(model.displayName).fontSize(F.Body2).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
          .fontColor(this.selected(model)?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
      }
      if(this.selected(model)) { Image($r('app.media.ic_rounded_check')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.miuix_primary')).accessibilityText($r('app.string.ui_current_model_a0af8f')) }
    }.width('100%').padding({left:S.Dp12,right:S.Dp12,top:S.Dp11,bottom:S.Dp11}).borderRadius(S.Dp12)
      .enabled(!this.state.pickerPending && !this.state.chat.active && !this.state.busy)
      .onClick(()=>this.controller?.confirmPickerModel(model)).accessibilitySelected(this.selected(model))
    }.width('100%').padding({left:this.isSheet?S.Dp12:S.Dp8,right:this.isSheet?S.Dp12:S.Dp8})
  }
  build() {
    Column() {
      if(this.isSheet) {
        TextInput({text:this.typedQuery.show(this.state.modelQuery),placeholder:$r('app.string.ui_search_model_df5586')})
          .fontSize(F.Body1).margin({left:S.Dp20,right:S.Dp20,top:S.Dp4,bottom:S.Dp8})
          .onChange((query:string)=>this.controller?.searchModels(this.typedQuery.typed(query)))
        if(this.state.picker.providerGroups.length>1) {
          Scroll() {
            Row({space:S.Dp8}) {
              EtaChoiceChip({text:$r('app.string.model_picker_filter_all'),selected:this.state.pickerFilter===null,onAction:()=>this.controller?.filterPickerProvider(null)})
              ForEach(this.state.picker.providerGroups,(group:AgentModelProviderGroupUi)=>{
                EtaChoiceChip({text:group.providerName,selected:this.state.pickerFilter===group.providerId,onAction:()=>this.controller?.filterPickerProvider(group.providerId)})
              },(group:AgentModelProviderGroupUi)=>renderKey(group.providerId,group))
            }.padding({left:S.Dp20,right:S.Dp20})
          }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).margin({bottom:S.Dp6})
        }
      }
      List({scroller:this.scroller}) {
        if(this.showsPresets()){
          ForEach(this.presets,(preset:ModelPreset,index:number)=>{
            ListItem(){this.presetRow(preset,index,this.state.chat.id)}
          },(preset:ModelPreset,index:number)=>this.presetKey(preset,index))
          if(this.presets.length>0){ListItem(){Divider().color($r('app.color.miuix_outline')).margin({left:S.Dp12,right:S.Dp12})}}
        }
        if(this.state.pickerGroups.length===0) { ListItem(){Text($r('app.string.page_no_matching_model_found_ae7e96')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).textAlign(TextAlign.Center).width('100%').padding({left:S.Dp20,right:S.Dp20,top:S.Dp48,bottom:S.Dp48})} }
        LazyForEach(this.dataSource,(entry:PickerEntry)=>{
          ListItem() {
            if(entry.model!==null) {this.modelRow(entry.model)}
            else {Text(entry.title).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1)
              .textOverflow({overflow:TextOverflow.Ellipsis}).padding({left:this.isSheet?S.Dp24:S.Dp20,right:this.isSheet?S.Dp24:S.Dp20,top:S.Dp14,bottom:S.Dp4})}
          }
        },(entry:PickerEntry)=>renderKey(entry.key,entry))
      }.id('model-preset-picker-list').width('100%').layoutWeight(1).padding({top:S.Dp2,bottom:this.isSheet?S.Dp12:S.Dp6}).scrollBar(BarState.Auto).onAppear(()=>{try{this.scroller.scrollToIndex(this.selectedIndex,false);}catch(_){}})
    }.width('100%').height(this.isSheet?'100%':this.quickHeight()).backgroundColor($r('app.color.miuix_surface'))
  }
}
