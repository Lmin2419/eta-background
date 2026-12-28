// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageSelection.kt and AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { DeleteSelectedResult } from '../../../core/pang/data/selectedMessageDeletion';
import { FoundationController } from '../../../core/foundation/controller';
import { ChatMessageSelectionView,emptyChatMessageSelection } from '../../../core/pang/data/presentedChatSelection';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { PangTypography as T, PangSpacing as G } from '../../../core/eta/pangTokens';
import { copyEtaText } from '../../../platform/EtaTextActions';
import { shareSelectionText } from '../../../platform/ShareDevice';

@Component
export struct ChatMessageSelectionBar {
  @Prop selection:ChatMessageSelectionView=emptyChatMessageSelection();
  controller:FoundationController|undefined=undefined;
  private mountedId:string='';
  private mountedSession:number=0;
  @State private working:boolean=false;
  @State private confirming:boolean=false;
  @State private failure:string='';
  private mounted:boolean=false;

  aboutToAppear():void{
    this.mounted=true;
    this.mountedId=this.selection.conversationId;
    this.mountedSession=this.selection.session;
  }
  aboutToDisappear():void{this.mounted=false;}
  private countLabel():ResourceStr {
    return $r('app.string.pang_message_selection_count_fallback',String(this.selection.selectedIds.length));
  }
  private canExportSelection():boolean{return this.selection.selectedIds.length>0&&!this.working&&!this.confirming&&!this.selection.previewOpen;}
  private toast(message:ResourceStr):void{
    if(this.mounted)this.getUIContext().getPromptAction().showToast({message});
  }
  private async exportText(share:boolean):Promise<void>{
    const view=this.selection,controller=this.controller;
    if(!controller||!this.canExportSelection()||view.conversationId!==this.mountedId||view.session!==this.mountedSession)return;
    this.working=true;
    try{
      const host=this.getUIContext().getHostContext() as common.UIAbilityContext;
      const resources=host.resourceManager;
      const user=controller.ports.selectionLabels?.user??resources.getStringSync($r('app.string.message_selection_user').id);
      const app=controller.ports.selectionLabels?.app??resources.getStringSync($r('app.string.app_name').id);
      const text=controller.readSelectedMessageText(view,user,app);
      if(!text){this.toast($r('app.string.longimage39_selection_changed'));return;}
      if(share){
        if(controller.ports.shareSelectionText)await controller.ports.shareSelectionText(text);
        else await shareSelectionText(host,text);
      }else{
        const count=view.selectedIds.length;
        const copied=$r('app.plural.message_selection_copied',count,count);
        const copy=controller.ports.copySelectionText??copyEtaText;
        await copy(text);
        this.toast(copied);
      }
      controller.completeSelectedMessageText(view);
    }catch(_){
      if(this.mounted)this.failure=share?'share':'copy';
    }finally{
      if(this.mounted)this.working=false;
    }
  }
  private askDelete():void {
    const controller=this.controller;
    if(!controller||!this.canExportSelection()||!controller.canDeleteSelectedMessages(this.mountedId))return;
    const s=this.selection;
    if(s.conversationId!==this.mountedId||s.session!==this.mountedSession)return;
    // The selection prop can change while a system dialog is displayed.
    const target:ChatMessageSelectionView={active:s.active,session:s.session,conversationId:s.conversationId,
      selectedIds:s.selectedIds.slice(),eligibleIds:s.eligibleIds.slice(),previewOpen:s.previewOpen,pageToken:s.pageToken};
    this.deleteDialog(target,controller.ports.chats.contentRevision);
  }
  private deleteDialog(view:ChatMessageSelectionView,revision:number,result?:DeleteSelectedResult):void {
    if(!this.mounted||this.working)return;
    const count=view.selectedIds.length;
    this.confirming=true;
    const title=$r('app.string.chat_delete_selected');
    if(result==='Changed'||result==='Unmapped'){
      this.getUIContext().showAlertDialog({title,
        message:result==='Changed'?$r('app.string.chat_delete_changed'):$r('app.string.chat_delete_unmapped'),
        cancel:()=>{this.confirming=false;},
        confirm:{value:$r('app.string.action_confirm'),action:()=>{this.confirming=false;}}});
      return;
    }
    this.getUIContext().showAlertDialog({title,
      message:result==='WriteFailed'?$r('app.string.chat_delete_write_failed'):$r('app.plural.chat_delete_count',count,count),
      cancel:()=>{this.confirming=false;},
      primaryButton:{value:$r('app.string.action_cancel'),action:()=>{this.confirming=false;}},
      secondaryButton:{value:result==='WriteFailed'?$r('app.string.action_retry'):$r('app.string.action_delete'),
        fontColor:$r('app.color.pang_danger'),action:()=>{this.confirming=false;void this.confirmDelete(view,revision);}}});
  }
  private async confirmDelete(view:ChatMessageSelectionView,revision:number):Promise<void>{
    if(!this.mounted||this.working||!this.controller)return;
    this.working=true;
    const result=await this.controller.deleteSelectedMessages(view,revision);
    if(!this.mounted)return;
    this.working=false;
    if(result!=='Saved')this.deleteDialog(view,revision,result);
  }
  @Builder private trash(){
    Button({type:ButtonType.Circle}){
      Image($r('app.media.pang_native_reply_delete')).width(S.Dp20).height(S.Dp20)
        .fillColor(this.canExportSelection()?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
    }.id('pang-message-selection-delete').width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0)
      .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.chat_delete_selected'))
      .enabled(this.canExportSelection()).onClick(()=>this.askDelete())
  }
  @Builder private icon(share:boolean){
    Button({type:ButtonType.Circle}){
      Image(share?$r('app.media.pang_chat_ios_share'):$r('app.media.pang_native_reply_content_copy'))
        .width(S.Dp20).height(S.Dp20)
        .fillColor(this.canExportSelection()?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
    }.id(share?'pang-message-selection-share':'pang-message-selection-copy')
      .width(G.MinTouchTarget).height(G.MinTouchTarget).padding(0).backgroundColor($r('app.color.eta_transparent'))
      .accessibilityText(share?$r('app.string.message_selection_share'):$r('app.string.ui_copy_4edd1d'))
      .enabled(this.canExportSelection()).onClick(()=>{void this.exportText(share);})
  }
  @Builder private actions(){
    Column({space:S.Dp8}){
      Button($r('app.string.longimage39_preview')).id('pang-selected-long-image-open').width('100%')
        .constraintSize({minHeight:G.MinTouchTarget}).fontSize(T.Subhead)
        .fontColor(this.canExportSelection()?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
        .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.longimage39_preview'))
        .enabled(this.canExportSelection()).onClick(()=>{
          if(!this.controller?.openSelectedLongImage(this.selection.pageToken,this.mountedId,this.mountedSession)){
            this.toast($r('app.string.longimage39_failed'));
          }
        })
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center}){
        Text(this.countLabel()).id('pang-message-selection-count').fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
        Row({space:S.Dp4}){
          this.icon(false)
          this.icon(true)
          if(this.controller?.canDeleteSelectedMessages(this.selection.conversationId)){this.trash()}
          Button($r('app.string.action_cancel')).id('pang-message-selection-cancel')
            .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).fontSize(T.Subhead)
            .padding({left:S.Dp8,right:S.Dp8}).fontColor($r('app.color.pang_text_primary'))
            .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.action_cancel'))
            .enabled(!this.working&&!this.confirming).onClick(()=>this.controller?.cancelMessageSelection(this.mountedId,this.mountedSession))
        }
      }.width('100%').constraintSize({minHeight:S.Dp56}).padding({left:S.Dp18,right:S.Dp8})
        .borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_sunken'))
    }.width('100%').visibility(this.failure?Visibility.Hidden:Visibility.Visible)
  }
  build(){
    Stack(){
      // Keep the original toolbar measured. A failed write is actionable in
      // the same space and cannot hide the message or discard its selection.
      this.actions()
      if(this.failure){
        Column({space:S.Dp8}){
          Text(this.failure==='share'?$r('app.string.ui_misc_share_failed'):$r('app.string.pang_trial_copy_failed'))
            .id('pang-selection-error').fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
            .textAlign(TextAlign.Center)
          Button($r('app.string.action_confirm')).id('pang-selection-error-close')
            .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).padding({left:S.Dp16,right:S.Dp16})
            .fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
            .accessibilityText($r('app.string.action_confirm')).onClick(()=>{this.failure='';})
        }.width('100%')
      }
    }.width('100%').padding({left:S.Dp12,right:S.Dp12,bottom:S.Dp12}).backgroundColor($r('app.color.pang_canvas')).id('pang-message-selection-bar')
  }
}
