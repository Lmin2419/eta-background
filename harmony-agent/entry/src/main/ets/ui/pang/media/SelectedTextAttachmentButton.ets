// Attachment entry pattern from AgentChatFileAttachments.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The preview-only text reader is a separate choice below the three attachment actions.
import { EtaDialogContent, MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { FoundationController } from '../../../core/foundation/controller';
import { AttachmentKind } from '../../../core/pang/media/chatAttachments';
import { common } from '@kit.AbilityKit';
import { LocalTextPage } from '../../../core/pang/media/selectedTextPreview';
import { chooseSelectedText } from '../../../core/pang/media/selectedTextPicker';
import { SelectedTextDocumentPicker } from '../../../platform/pang/media/SelectedTextDocumentPicker';
import { SelectedTextDocumentViewer } from './SelectedTextDocumentViewer';
import { EtaChatDefaults as C,EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

import { conversationSize } from '../chat/ConversationSize';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { reasoningEffortName } from '../model/ReasoningLabels';
import { pickerEffortLevels,commitPickerEffort,EffortSnapshot,SliderChoice } from '../../../core/pang/model/modelPickerPresentation';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';

// Ported from ui/components/EtaEffortSlider.kt. Sliding only previews a level.
// A tap or release commits against the exact model and conversation on opening.
@Component
struct AttachmentEffortSlider {
  controller:FoundationController|undefined=undefined;
  @Prop owner:string='';
  @State private levels:SliderChoice[]=[];
  @State private levelIndex:number=0;
  @State private saving:boolean=false;
  @State private saveFailed:boolean=false;
  private original:EffortSnapshot|undefined=undefined;
  private snapshot():EffortSnapshot|undefined{
    const owner=this.controller;
    if(!owner)return undefined;
    const chat=owner.snapshot().chat,choice=owner.reasoningChoices(chat.id);
    if(chat.id!==this.owner||chat.active||chat.messageEdit||choice.locked)return undefined;
    return {chatId:chat.id,profileId:chat.profileId,modelId:chat.model,efforts:choice.efforts,locked:false};
  }
  aboutToAppear():void{this.refresh();}
  private refresh():void{
    this.original=this.snapshot();
    this.levels=pickerEffortLevels(this.original?.efforts||[]);
    this.levelIndex=Math.max(0,this.levels.indexOf(this.controller?.reasoningChoices(this.owner).override??null));
  }
  private async select(index:number):Promise<void>{
    const now=this.snapshot(),owner=this.controller;
    if(this.saving)return;
    if(!now||!this.original||!owner){this.refresh();return;}
    const choice=commitPickerEffort(this.original,now,index);
    if(choice===undefined||choice===owner.reasoningChoices(now.chatId).override){this.refresh();return;}
    this.saving=true;this.saveFailed=false;
    try{this.saveFailed=!await owner.setConversationReasoning(now.chatId,choice);}
    catch(_){this.saveFailed=true;}
    finally{this.saving=false;this.refresh();}
  }
  private textSize(base:number):string{return conversationSize(this.getUIContext(),base);}
  build(){
    if(this.levels.length>1){
      Column(){
        Row({space:S.Dp8}){
          Text($r('app.string.hig_reasoning')).fontColor($r('app.color.pang_text_primary')).fontSize(this.textSize(T.RowTitle))
            .lineHeight(this.textSize(T.RowTitleLineHeight)).layoutWeight(1)
          Text(reasoningEffortName(this.levels[this.levelIndex])).id('attachment-effort-caption')
            .fontColor($r('app.color.pang_text_secondary')).fontSize(this.textSize(T.Subhead))
            .lineHeight(this.textSize(T.SubheadLineHeight))
        }.width('100%')
        Slider({min:0,max:this.levels.length-1,value:this.levelIndex,step:1,style:SliderStyle.OutSet})
          .id('attachment-effort-slider').showSteps(true).showTips(false)
          .blockSize({width:S.Dp26,height:S.Dp26}).stepSize(S.Dp8).trackThickness(S.Dp4)
          .selectedColor($r('app.color.pang_text_primary')).width('100%').height(S.Dp44).enabled(!this.saving)
          .accessibilityText($r('app.string.hig_reasoning'))
          .accessibilityDescription(reasoningEffortName(this.levels[this.levelIndex]))
          .onChange((value:number,mode:SliderChangeMode)=>{
            if(this.saving)return;
            if(value!==this.levelIndex&&mode===SliderChangeMode.Moving)EtaHaptics.perform(EtaHaptic.TextHandleMove);
            this.levelIndex=value;
            if(mode===SliderChangeMode.Click||mode===SliderChangeMode.End)void this.select(value);
          })
        Row(){
          Text($r('app.string.eta_effort_faster')).fontSize(this.textSize(T.Caption))
            .lineHeight(this.textSize(T.CaptionLineHeight)).fontColor($r('app.color.pang_text_tertiary'))
          Text($r('app.string.eta_effort_deeper')).fontSize(this.textSize(T.Caption))
            .lineHeight(this.textSize(T.CaptionLineHeight)).fontColor($r('app.color.pang_text_tertiary'))
        }.width('100%').justifyContent(FlexAlign.SpaceBetween)
        if(this.saveFailed){
          Text($r('app.string.provider_save_failed')).id('attachment-effort-error')
            .fontSize(F.Footnote1).fontColor($r('app.color.miuix_error')).width('100%').margin({top:S.Dp8})
        }
      }.width('100%').backgroundColor($r('app.color.pang_control_fill')).borderRadius(S.Dp20)
        .padding({left:S.Dp16,right:S.Dp16,top:S.Dp14,bottom:S.Dp12}).margin({bottom:S.Dp8})
    }
  }
}

@CustomDialog
struct AttachmentPathDialog {
  controller?:CustomDialogController;
  choose:(path:string)=>void=()=>{};
  @State private pathValue:string='';
  @Builder private body(){
    Column({space:12}){
      TextInput({text:this.pathValue,placeholder:$r('app.string.ui_absolute_path_9ac6fc')})
        .id('attachment-absolute-path').constraintSize({minHeight:48}).onChange((value:string)=>{this.pathValue=value;})
      MiuixDialogActions({cancelId:'attachment-cancel-path',confirmId:'attachment-confirm-path',
        confirmText:$r('app.string.attachment_add'),confirmEnabled:this.pathValue.trim().startsWith('/'),
        onCancel:():void=>{this.controller?.close();},onConfirm:():void=>{
          const value=this.pathValue.trim();this.controller?.close();this.choose(value);
        }})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.ui_input_file_path_36d474'),
      summary:$r('app.string.pang_attachment_selected_only'),content:()=>{this.body();}})
  }
}

@Component
export struct SelectedTextAttachmentButton {
  onCommand?:()=>void;
  private commandOwner:string='';
  private pathOwner:string='';
  private dialog?:CustomDialogController;
  private async addPath(kind:'folder'|'path',value:string=''):Promise<void>{
    const controller=this.controller;
    if(!controller||this.owner!==controller.snapshot().chat.id)return;
    const before=controller.snapshot().chat.attachments?.length||0;
    if(await controller.pickAttachment(kind,value)&&this.mounted&&this.owner===controller.snapshot().chat.id&&
      (controller.snapshot().chat.attachments?.length||0)>before){
      this.getUIContext().getPromptAction().showToast({message:$r('app.string.state_ui_the_selected_path_has_been_added_42b432')});
    }
  }
  private closed():void{
    const owner=this.commandOwner,pathOwner=this.pathOwner;
    this.pathOwner='';
    if(this.mounted&&pathOwner&&pathOwner===this.owner){
      this.dialog=new CustomDialogController({builder:AttachmentPathDialog({choose:(value:string)=>{
        if(this.mounted&&this.owner===pathOwner)void this.addPath('path',value);
      }}),customStyle:true,alignment:DialogAlignment.Center,autoCancel:true});
      this.dialog.open();
    }
    this.commandOwner='';this.reset();
    if(this.mounted&&owner&&owner===this.owner)this.onCommand?.();
  }
  controller:FoundationController|undefined=undefined;
  @Prop canAsk:boolean=false;
  onAsk:()=>void=()=>{};
  @Prop @Watch('ownerChanged') owner:string='';
  @State private sheetVisible:boolean=false;
  @State private pending:boolean=false;
  @State private failed:boolean=false;
  @State private pages:readonly LocalTextPage[]=[];
  private mounted:boolean=false;
  private generation:number=0;
  private reading:boolean=false;
  aboutToAppear():void{this.mounted=true;}
  aboutToDisappear():void{this.mounted=false;this.dialog?.close();this.reset();}
  private ownerChanged():void{this.dialog?.close();this.dismiss();}
  private reset():void{this.generation++;this.pages=[];this.failed=false;this.pending=false;}
  private dismiss():void{this.reset();this.sheetVisible=false;}
  private async choose():Promise<void>{
    if(!this.mounted||!this.sheetVisible||this.reading||!this.owner)return;
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    if(!context){this.controller?.log('ui','attachment.text.picker.context');this.failed=true;return;}
    const generation=++this.generation,owner=this.owner;
    this.reading=true;this.pending=true;this.failed=false;this.pages=[];
    try{
      const current=()=>this.mounted&&this.sheetVisible&&this.generation===generation&&this.owner===owner;
      const answer=await chooseSelectedText(new SelectedTextDocumentPicker(context),current);
      if(!current())return;
      if(answer.status==='opened'){this.pages=answer.pages;}
      else if(answer.status!=='cancelled'){
        this.controller?.log('storage','attachment.text.reader',answer.status);this.failed=true;
      }
    }finally{this.reading=false;if(this.mounted){this.pending=false;}}
  }
  @Builder private tile(kind:AttachmentKind|'folder',label:Resource,icon:Resource){
    Button({type:ButtonType.Normal}){
      Column({space:8}){
        Image(icon).width(24).height(24).fillColor($r('app.color.pang_text_primary'))
        Text(label).fontSize(F.Footnote1).lineHeight(18).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%').padding({left:4,right:4,top:16,bottom:16})
    }.layoutWeight(1).padding(0).borderRadius(16).backgroundColor($r('app.color.pang_control_fill'))
      .id('pang-attachment-pick-'+kind).accessibilityText(label).enabled(!this.pending&&!!this.controller&&!!this.owner)
      .onClick(()=>{
        this.dismiss();
        if(kind==='folder')void this.addPath('folder');
        else void this.controller?.pickAttachment(kind);
      })
  }
  @Builder private pick(kind:'commands'|'path',label:Resource,icon:Resource) {
    Button({type:ButtonType.Normal}){
      Row({space:S.Dp12}){
        Image(icon).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))
        Text(label).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).layoutWeight(1)
      }.width('100%').padding(S.Dp12)
    }.id('pang-attachment-pick-'+kind).width('100%').accessibilityText(label)
      .constraintSize({minHeight:S.Dp48}).enabled(!this.pending&&!!this.controller&&!!this.owner).backgroundColor($r('app.color.eta_transparent')).onClick(()=>{
      if(kind==='commands'){this.commandOwner=this.owner;this.dismiss();return;}
      this.pathOwner=this.owner;this.dismiss();
    })
  }
  @Builder private content(){
    Column(){
      if(this.pages.length){
        SelectedTextDocumentViewer({pages:this.pages,onClose:()=>this.dismiss()})
      }else{
        Row(){
          Blank().width(S.Dp48)
          Text($r('app.string.attachment_add')).fontSize(F.Body1).fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).layoutWeight(1)
          Button({type:ButtonType.Circle}){
            Image($r('app.media.pang_symbol_close')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.pang_text_primary'))
          }.id('pang-attachment-preview-close').width(S.Dp48).height(S.Dp48).padding(0)
            .backgroundColor($r('app.color.pang_control_fill')).accessibilityText($r('app.string.action_close'))
            .onClick(()=>this.dismiss())
        }.width('100%')
        Scroll(){
          Column(){
            if(this.canAsk){
              Button($r('app.string.ask_pang')).id('ask-draft').width('100%').constraintSize({minHeight:S.Dp48})
                .fontSize(F.Body1).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
                .onClick(()=>{this.dismiss();this.onAsk();})
            }
            Row({space:8}){
              this.tile('camera',$r('app.string.attachment_camera'),$r('app.media.ic_rounded_photo_camera'))
              this.tile('image',$r('app.string.attachment_image'),$r('app.media.pang_symbol_image'))
              this.tile('file',$r('app.string.attachment_file'),$r('app.media.pang_symbol_description'))
              this.tile('folder',$r('app.string.attachment_folder'),$r('app.media.ic_rounded_folder'))
            }.width('100%').margin({bottom:12})
            Text($r('app.string.chat50_folder_purpose')).id('pang-attachment-folder-purpose').width('100%')
              .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({bottom:S.Dp8})
            AttachmentEffortSlider({controller:this.controller,owner:this.owner})
            if(this.onCommand){this.pick('commands',$r('app.string.hig_commands'),$r('app.media.ic_rounded_keyboard_command_key'))}
            this.pick('path',$r('app.string.attachment_enter_path'),$r('app.media.ic_rounded_insert_drive_file'))
            Divider().margin({top:S.Dp8,bottom:S.Dp12})
            Row(){
              Button({type:ButtonType.Normal}){
                Column({space:S.Dp8}){
                  Image($r('app.media.pang_symbol_description')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))
                  Text($r('app.string.doc_source')).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface'))
                }.padding(S.Dp12)
              }.id('pang-attachment-preview-file').accessibilityText($r('app.string.doc_source'))
                .enabled(!this.pending&&!!this.owner).backgroundColor($r('app.color.miuix_surface_container_high')).onClick(()=>{void this.choose();})
            }.width('100%').justifyContent(FlexAlign.Start)
            Text($r('app.string.pang_attachment_preview_limit')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
            if(this.pending){LoadingProgress().width(S.Dp24).height(S.Dp24)}
            if(this.failed){Text($r('app.string.doc_unavailable')).fontSize(F.Body1).fontColor($r('app.color.miuix_error'))}
          }.width('100%')
        }.width('100%').align(Alignment.Top).flexShrink(1)
      }
    }.width('100%').height(this.pages.length?'100%':'auto').padding(this.pages.length?S.Dp0:S.Dp16)
  }
  build(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.pang_symbol_add')).width(C.ActionIconSize).height(C.ActionIconSize).fillColor($r('app.color.miuix_on_surface_variant_actions'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-attachment-preview-add').accessibilityText($r('app.string.ui_add_attachment_dba9e8'))
      .enabled(!!this.owner&&!this.reading).onClick(()=>{hideKeyboard(this.getUIContext());this.reset();this.sheetVisible=true;})
      .bindSheet($$this.sheetVisible,this.content,{height:this.pages.length?SheetSize.LARGE:SheetSize.FIT_CONTENT,showClose:false,backgroundColor:$r('app.color.miuix_surface'),onDisappear:()=>this.closed()})
  }
}
