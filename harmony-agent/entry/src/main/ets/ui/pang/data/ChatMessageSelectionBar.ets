// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageSelection.kt and AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { ChatMessageDeletionDialog } from './ChatMessageDeletionDialog';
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
  private deletion?:CustomDialogController;
  private generation:number=0;

  aboutToAppear():void{
    this.mounted=true;
    this.mountedId=this.selection.conversationId;
    this.mountedSession=this.selection.session;
  }
  aboutToDisappear():void{this.mounted=false;this.dismissDelete(this.generation);}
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
    const revision=controller.ports.chats.contentRevision;
    const token=++this.generation;
    this.confirming=true;
    this.deletion=new CustomDialogController({
      builder:ChatMessageDeletionDialog({count:target.selectedIds.length,
        onCancel:()=>this.dismissDelete(token),
        onSave:()=>this.confirmDelete(token,target,revision)}),
      customStyle:true,
      onWillDismiss:(action:DismissDialogAction)=>{
        if(!this.working&&token===this.generation){this.dismissDelete(token,false);action.dismiss();}
      },
      cancel:()=>this.dismissDelete(token,false)
    });
    this.deletion.open();
  }
  private dismissDelete(token:number,close:boolean=true):void{
    if(!this.deletion||token!==this.generation)return;
    const dialog=this.deletion;
    this.generation++;
    this.deletion=undefined;
    if(this.mounted)this.confirming=false;
    if(close)dialog.close();
  }
  private async confirmDelete(token:number,view:ChatMessageSelectionView,revision:number):Promise<DeleteSelectedResult>{
    if(!this.mounted||token!==this.generation||this.working||!this.controller)return 'Changed';
    this.working=true;
    try{
      const result=await this.controller.deleteSelectedMessages(view,revision);
      if(result==='Saved')this.dismissDelete(token);
      return result;
    }catch(_){
      return 'WriteFailed';
    }finally{
      if(this.mounted)this.working=false;
    }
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
    Column({space:S.Dp6}){
      Button($r('app.string.longimage39_preview')).id('pang-selected-long-image-open').width('100%')
        .constraintSize({minHeight:G.MinTouchTarget}).fontSize(T.Callout-S.Dp0_5).fontWeight(FontWeight.Regular)
        .fontColor(this.canExportSelection()?$r('app.color.pang_text_primary'):$r('app.color.pang_text_tertiary'))
        .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.longimage39_preview'))
        .enabled(this.canExportSelection()).onClick(()=>{
          if(!this.controller?.openSelectedLongImage(this.selection.pageToken,this.mountedId,this.mountedSession)){
            this.toast($r('app.string.longimage39_failed'));
          }
        })
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.SpaceBetween,alignItems:ItemAlign.Center}){
        Text(this.countLabel()).id('pang-message-selection-count').fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
        // Android places 4vp between 44vp targets. Keep the same center
        // distance with our 48vp touch areas, including the cover display.
        Row(){
          this.icon(false)
          this.icon(true)
          if(this.controller?.canDeleteSelectedMessages(this.selection.conversationId)){this.trash()}
          Button($r('app.string.action_cancel')).id('pang-message-selection-cancel')
            .constraintSize({minHeight:G.MinTouchTarget,minWidth:G.MinTouchTarget}).flexShrink(1).fontSize(T.Footnote).fontWeight(FontWeight.Medium)
            .padding({left:S.Dp12,right:S.Dp12}).fontColor($r('app.color.pang_text_primary'))
            .backgroundColor($r('app.color.eta_transparent')).accessibilityText($r('app.string.action_cancel'))
            .enabled(!this.working&&!this.confirming).onClick(()=>this.controller?.cancelMessageSelection(this.mountedId,this.mountedSession))
        }.constraintSize({maxWidth:'100%'})
      // Flex adds its insets outside the minimum. Four above and below the
      // 48vp hit area give the 56dp Android bar when it fits on one line.
      }.width('100%').constraintSize({minHeight:G.MinTouchTarget}).padding({left:S.Dp18,right:S.Dp8,top:S.Dp4,bottom:S.Dp4})
        .borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_raised'))
        .shadow({radius:S.Dp8,color:$r('app.color.eta_input_shadow')})
    }.width('100%').visibility(this.failure?Visibility.Hidden:Visibility.Visible)
  }
  build(){
    // Android nests this floating bar inside the composer insets. Keep the
    // 48vp targets and allow the count to wrap above the actions on covers.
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
    }.width('100%').constraintSize({maxWidth:720})
      .padding({left:S.Dp24,right:S.Dp24,bottom:S.Dp24}).backgroundColor($r('app.color.pang_canvas')).id('pang-message-selection-bar')
  }
}
