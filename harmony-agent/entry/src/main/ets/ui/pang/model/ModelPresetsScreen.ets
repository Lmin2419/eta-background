// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/settings/ModelPresetsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The picker and settings screen share the validated preset name form.
import { TypedText } from '../../../core/eta/typedText';
import { FoundationController,ShellState,emptyShellState } from '../../../core/foundation/controller';
import { ModelPresetRepository,ModelPreset,PresetTarget,validPresetName,availablePresetModel,presetGroupRenderKey } from '../../../core/pang/model/modelPresets';
import { reasoningEffortLevel } from './ReasoningLabels';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup,EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { EtaDialogContent,MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { EtaTextButton } from '../../eta/components/EtaControls';
interface CapturedPresetTarget extends PresetTarget {chatId:string;currentEffort:ReasoningEffort|null}
@CustomDialog
export struct PresetNameDialog{
  controller?:CustomDialogController;
  @Prop title:ResourceStr='';
  @Prop initial:string='';
  @Prop targetModel:string='';
  @Prop targetEffort:ResourceStr='';
  @State private name:string='';
  private typedName:TypedText=new TypedText();
  @State private busy:boolean=false;
  @State private failed:boolean=false;
  onSave:(name:string)=>Promise<boolean>=async()=>false;
  private generation:number=0;
  aboutToAppear():void{this.generation++;this.name=this.initial;}
  aboutToDisappear():void{this.generation++;}

  private async save():Promise<void>{
    if(this.busy||!validPresetName(this.name))return;
    const token=this.generation;
    this.busy=true;this.failed=false;
    try{
      const saved=await this.onSave(this.name.trim());
      if(token!==this.generation)return;
      if(saved)this.controller?.close();
      else this.failed=true;
    }catch(_){if(token===this.generation)this.failed=true;}
    finally{if(token===this.generation)this.busy=false;}
  }
  @Builder private content(){
    Row(){
      TextInput({text:this.typedName.show(this.name),placeholder:$r('app.string.model_presets_name_hint')})
        .fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_secondary'))
        .backgroundColor($r('app.color.eta_transparent')).caretColor($r('app.color.pang_accent')).enabled(!this.busy)
        .layoutWeight(1).constraintSize({minHeight:S.Dp48}).defaultFocus(true).enterKeyType(EnterKeyType.Done)
        .id('model-preset-name').onChange((name:string)=>{this.name=this.typedName.typed(name);})
        .onSubmit(()=>{void this.save();})
      if(this.name.length>0){
        Button({type:ButtonType.Normal}){
          Image($r('app.media.ic_rounded_close')).width(S.Dp18).height(S.Dp18)
            .fillColor($r('app.color.miuix_on_surface_variant_summary'))
        }.id('model-preset-clear').accessibilityText($r('app.string.tool_clear_text')).enabled(!this.busy)
          .width(S.Dp48).height(S.Dp48).padding(S.Dp0).margin({right:S.Dp4})
          .backgroundColor($r('app.color.eta_transparent'))
          .onClick(()=>{if(!this.busy){this.name=this.typedName.typed('');this.failed=false;}})
      }
    }.width('100%').backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(S.Dp14)
    if(this.failed){
      Text($r('app.string.provider_save_failed')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error')).margin({top:S.Dp8})
    }
    MiuixDialogActions({confirmId:'model-preset-save',cancelId:'model-preset-cancel',
      confirmText:$r('app.string.action_save'),cancelEnabled:!this.busy,confirmEnabled:!this.busy&&validPresetName(this.name),
      onCancel:()=>{this.controller?.close();},onConfirm:()=>{void this.save();}}).margin({top:S.Dp16})
  }
  @Builder private presetContent(){
    if(this.targetModel){
      Row({space:S.Dp4}){
        Text(this.targetModel).flexShrink(1).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        if(this.targetEffort){
          Text('·').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          Text(this.targetEffort).id('model-preset-target-effort').fontSize(F.Body2)
            .fontColor($r('app.color.miuix_on_surface_variant_summary'))
        }
      }.width('100%').margin({bottom:S.Dp8})
    }
    this.content()
  }
  build(){
    EtaDialogContent({title:this.title,content:()=>{this.presetContent();}}).margin(S.Dp24)
  }
}
@CustomDialog
struct DeleteModelPresetDialog {
  controller?:CustomDialogController;
  @Prop name:string='';
  onDelete:()=>void=()=>{};
  @Builder private actions(){
    Row({space:S.Dp8}){
      EtaTextButton({controlId:'model-preset-cancel-delete',text:$r('app.string.action_cancel'),fill:true,
        onAction:()=>{this.controller?.close();}}).layoutWeight(1)
      EtaTextButton({controlId:'model-preset-confirm-delete',text:$r('app.string.ui_delete_3755f5'),fill:true,
        primary:true,destructive:true,onAction:()=>{this.onDelete();this.controller?.close();}}).layoutWeight(1)
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.ui_delete_3755f5'),summary:this.name,content:()=>{this.actions();}}).margin(S.Dp24)
  }
}
@Component
struct PresetRow{
  @Prop preset:ModelPreset={id:'',name:'',profileId:'',modelId:'',effort:null};
  @Prop modelLabel:ResourceStr='';
  @Prop effortLabel:ResourceStr='';
  @Prop rowEnabled:boolean=true;
  onRename:()=>void=()=>{};
  onRemove:()=>void=()=>{};
  @State private menuVisible:boolean=false;
  private pending:'rename'|'remove'|''='';
  private pendingId:string='';
  aboutToDisappear():void{this.pending='';this.pendingId='';}
  private choose(action:'rename'|'remove'):void{
    if(!this.menuVisible||!this.rowEnabled||this.pending)return;
    this.pendingId=this.preset.id;
    this.pending=action;
    this.menuVisible=false;
  }
  // MenuItem.onClick still runs behind the native menu's input mask.
  private finishMenu():void{
    this.menuVisible=false;
    const id=this.pendingId,action=this.pending;
    this.pending='';this.pendingId='';
    if(!this.rowEnabled||!id||this.preset.id!==id)return;
    if(action==='rename')this.onRename();
    else if(action==='remove')this.onRemove();
  }
  @Builder private menu(){
    Menu(){
      MenuItem({content:$r('app.string.action_rename')}).onClick(()=>this.choose('rename'))
      MenuItem({content:$r('app.string.ui_delete_3755f5')}).onClick(()=>this.choose('remove'))
    }
  }
  @Builder private rowTitle(){
    Column({space:S.Dp2}){
      Text(this.preset.name).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).width('100%')
        .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      Row({space:S.Dp4}){
        Text(this.modelLabel).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(1)
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Text('·').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).flexShrink(0)
        Text(this.effortLabel).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      }.width('100%')
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private arrow(){
    Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Dp8).height(S.Dp14)
      .fillColor($r('app.color.eta_preference_arrow')).matchTextDirection(true).accessibilityLevel('no')
  }
  @Prop rowIndex:number=0;
  @State private slide:number=0;
  private dragStart:number=0;
  private closeOrShowMenu():void{
    if(this.pending||!this.rowEnabled)return;
    if(this.slide!==0)this.slide=0;
    else this.menuVisible=true;
  }
  build(){
    Stack({alignContent:Alignment.End}){
      if(this.slide<0){
        Row(){
          EtaTextButton({controlId:'model-preset-swipe-delete-'+this.rowIndex,text:$r('app.string.ui_delete_3755f5'),
            isEnabled:this.rowEnabled,onAction:()=>{this.slide=0;this.onRemove();}})
        }.width(96).justifyContent(FlexAlign.Center)
      }
      Column(){
        EtaPreferenceRow({controlId:'model-preset-row-'+this.preset.id,isEnabled:this.rowEnabled,hasCustomTitle:true,hasActions:true,
          titleAction:()=>{this.rowTitle();},endActions:()=>{this.arrow();},
          onAction:()=>this.closeOrShowMenu()}).bindMenu(this.menuVisible,this.menu,{onDisappear:()=>this.finishMenu()})
      }.width('100%').translate({x:this.slide})
        .gesture(PanGesture({direction:PanDirection.Horizontal})
          .onActionStart(()=>{this.dragStart=this.slide;})
          .onActionUpdate((event:GestureEvent)=>{
            if(this.rowEnabled&&!this.menuVisible)this.slide=Math.max(-96,Math.min(0,this.dragStart+event.offsetX));
          })
          .onActionCancel(()=>{this.slide=0;})
          .onActionEnd(()=>{this.slide=this.slide<=-48?-96:0;}))
    }.width('100%').clip(true).id('model-preset-gesture-'+this.rowIndex)
  }
}
@Component
export struct ModelPresetsScreen{
  @Prop state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  repository:ModelPresetRepository|undefined=undefined;
  onBack:()=>void=()=>{};
  @State private rows:ModelPreset[]=[];
  @State private busy:boolean=false;
  @State private loaded:boolean=false;
  @State private failed:boolean=false;
  private generation:number=0;
  @State private dialogFailed:boolean=false;
  private dialogSerial:number=0;
  private dialog:CustomDialogController|undefined=undefined;
  aboutToAppear():void{this.generation++;void this.load();}
  aboutToDisappear():void{
    this.generation++;this.dialogSerial++;this.dialogFailed=false;this.dialog?.close();this.dialog=undefined;this.rows=[];this.loaded=false;this.busy=false;this.failed=false;
  }
  private async load():Promise<void>{
    const repository=this.repository,token=this.generation;
    if(this.busy)return;
    this.busy=true;this.failed=false;this.loaded=false;
    try{
      if(!repository)throw Error('preset storage unavailable');
      const result=await repository.list();
      if(token===this.generation){this.rows=result;this.loaded=true;}
    }catch(_){if(token===this.generation)this.failed=true;}
    finally{if(token===this.generation)this.busy=false;}
  }
  private capture():CapturedPresetTarget|null{
    const owner=this.controller;if(!owner)return null;
    const live=owner.snapshot(),chat=live.chat;
    const choice=owner.reasoningChoices(chat.id);
    if(!live.ready||live.busy||chat.active||chat.messageEdit||chat.queuedMessages.length||choice.locked||!chat.id||!chat.profileId||!chat.model)return null;
    // Settings empty-state saves the existing inherited/default policy, as on Android;
    // The model picker can save a specific effort independently.
    const target:CapturedPresetTarget={chatId:chat.id,profileId:chat.profileId,modelId:chat.model,effort:null,currentEffort:choice.override};
    return availablePresetModel(live.providers,live.picker,target)?target:null;
  }
  private stillSelected(target:CapturedPresetTarget):boolean{
    const current=this.capture();
    return current!==null&&current.chatId===target.chatId&&current.profileId===target.profileId&&
      current.modelId===target.modelId&&current.currentEffort===target.currentEffort;
  }
  private modelLabel(preset:ModelPreset):ResourceStr{
    const option=availablePresetModel(this.state.providers,this.state.picker,preset);
    return option?option.displayName:$r('app.string.model_presets_unavailable');
  }
  private async save(name:string,expected:ModelPreset|null,captured:CapturedPresetTarget|null,token:number):Promise<boolean>{
    const repository=this.repository;
    if(!repository||this.busy||!this.loaded||token!==this.generation||!validPresetName(name))return false;
    this.busy=true;this.failed=false;
    try{
      let result:ModelPreset[];
      if(expected)result=await repository.rename(expected,name);
      else{
        if(!captured||!this.stillSelected(captured))return false;
        result=await repository.add(name,captured,()=>token===this.generation&&this.stillSelected(captured));
      }
      if(token===this.generation){this.rows=result;return true;}
      return false;
    }catch(_){if(token===this.generation)this.failed=true;return false;}
    finally{if(token===this.generation)this.busy=false;}
  }
  private releaseDialog(serial:number):void{
    if(this.dialogSerial!==serial)return;
    this.dialogSerial++;
    this.dialog=undefined;
  }
  private windowFailed(serial:number):void{
    if(this.dialogSerial!==serial)return;
    this.releaseDialog(serial);
    this.dialogFailed=true;
    this.controller?.log('ui','model.preset.dialog.open');
  }
  private openName(expected:ModelPreset|null):void{
    if(this.dialog||!this.loaded||this.busy||!this.repository)return;
    const captured=expected?null:this.capture();
    if(!expected&&!captured)return;
    const initial=expected?.name??(captured?availablePresetModel(this.state.providers,this.state.picker,captured)?.displayName||'':'');
    const token=this.generation,serial=++this.dialogSerial;
    this.dialogFailed=false;
    try{
      this.dialog=new CustomDialogController({builder:PresetNameDialog({
        title:expected?$r('app.string.model_presets_rename'):$r('app.string.model_presets_save_title'),
        initial,onSave:(name:string)=>serial===this.dialogSerial?this.save(name,expected,captured,token):Promise.resolve(false)}),
        customStyle:true,onDidDisappear:()=>this.releaseDialog(serial)});
      this.dialog.open();
    }catch(_){this.windowFailed(serial);}
  }
  private remove(expected:ModelPreset):void{
    if(this.dialog||!this.repository||this.busy||!this.loaded)return;
    const token=this.generation,serial=++this.dialogSerial;
    this.dialogFailed=false;
    let submitted=false;
    try{
      this.dialog=new CustomDialogController({builder:DeleteModelPresetDialog({name:expected.name,
        onDelete:()=>{
          if(submitted||serial!==this.dialogSerial)return;
          submitted=true;
          void this.removeConfirmed(expected,token);
        }}),customStyle:true,onDidDisappear:()=>this.releaseDialog(serial)});
      this.dialog.open();
    }catch(_){this.windowFailed(serial);}
  }
  private async removeConfirmed(expected:ModelPreset,token:number):Promise<void>{
    const repository=this.repository;
    if(!repository||this.busy||token!==this.generation||!this.loaded)return;
    this.busy=true;this.failed=false;
    try{const result=await repository.delete(expected,true);if(token===this.generation)this.rows=result;}
    catch(_){if(token===this.generation)this.failed=true;}
    finally{if(token===this.generation)this.busy=false;}
  }
  @Builder private empty(){
    Column(){
      Image($r('app.media.pang_preset_working')).width(S.Dp56).height(S.Dp56).objectFit(ImageFit.Contain).accessibilityLevel('no')
      Text(this.capture()?$r('app.string.layout_default_preset'):$r('app.string.layout_choose_model'))
        .fontSize(F.Headline1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).textAlign(TextAlign.Center)
        .margin({top:S.Dp16,bottom:S.Dp20})
      if(this.capture()){
        EtaTextButton({controlId:'model-preset-create',text:$r('app.string.model_presets_save_title'),isEnabled:!this.busy,
          onAction:()=>this.openName(null)})
      }else if(this.controller){
        EtaTextButton({text:$r('app.string.ui_model_provider_e8c7f5'),isEnabled:!this.busy,
          onAction:()=>this.controller?.navigate('providers')})
      }else{
        EtaTextButton({text:$r('app.string.action_back'),isEnabled:!this.busy,onAction:()=>this.onBack()})
      }
    }.width('100%').padding({left:S.Dp24,right:S.Dp24,top:S.Dp32,bottom:S.Dp32})
  }
  @Builder private renderPresetRows(rows:ModelPreset[]){
    ForEach(rows,(preset:ModelPreset,index:number)=>{
      if(index>0){EtaPreferenceDivider({hasLeading:false})}
      PresetRow({preset,rowIndex:index,modelLabel:this.modelLabel(preset),effortLabel:reasoningEffortLevel(preset.effort),rowEnabled:!this.busy,
        onRename:()=>this.openName(preset),onRemove:()=>this.remove(preset)})
    },(preset:ModelPreset)=>preset.id+':'+preset.name+':'+String(preset.effort))
  }
  @Builder private list(){
    // A named builder binds the actual rows, rather than an inline captured ForEach.
    ForEach([this.rows],(rows:ModelPreset[])=>{
      EtaPreferenceGroup({content:()=>{this.renderPresetRows(rows);}})
    },(rows:ModelPreset[])=>presetGroupRenderKey(rows))
  }
  @Builder private content(){
    Column(){
      if(this.dialogFailed){
        Text($r('app.string.model_provider_confirm_unavailable')).id('model-presets-window-error')
          .fontSize(F.Body2).fontColor($r('app.color.miuix_error')).padding(S.Dp16)
      }
      if(this.busy&&!this.loaded){LoadingProgress().width(S.Dp24).height(S.Dp24).padding(S.Dp16)}
      if(this.failed){
        Text(this.loaded?$r('app.string.provider_save_failed'):$r('app.string.model_presets_read_failed'))
          .id('model-presets-error').fontSize(F.Body2).fontColor($r('app.color.miuix_error')).padding(S.Dp16)
        if(!this.loaded){EtaTextButton({controlId:'model-presets-retry',text:$r('app.string.action_retry'),onAction:()=>{void this.load();}})}
      }
      if(this.loaded){
        if(this.rows.length===0){this.empty()}
        else{
          this.list()
          Text($r('app.string.model_presets_hint')).id('model-presets-hint').width('100%')
            .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .padding({left:S.Dp32,right:S.Dp32,top:S.Dp6,bottom:S.Dp12})
        }
      }
    }.width('100%')
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.model_presets_title'),alignContentTop:true,
      blurEnabled:this.state.appearance.blurEnabled,content:()=>{this.content();},onBack:()=>{if(!this.busy)this.onBack();}})
  }
}
