// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ChatMessageItem.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// ChatMessageItem.kt @ bc970716 uses onExportConversation for this menu,
// so the confirmation identifies the conversation, including earlier turns.
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from './EtaControls';
import { EtaDialogContent } from './EtaDialogs';

@CustomDialog
export struct AnswerExportDialog {
  controller?:CustomDialogController;
  @Prop conversationTitle:string='';
  @Prop available:boolean=false;
  choose:()=>void=()=>{};
  @Builder private actions(){
    Column({space:S.Dp8}){
      Scroll(){
        Text(this.available?$r('app.string.pang_markdown_export_confirm',this.conversationTitle):
          $r('app.string.pang_markdown_export_unavailable'))
          .fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_secondary'))
          .textAlign(TextAlign.Center).width('100%')
      }.constraintSize({maxHeight:'40%'}).width('100%').scrollBar(BarState.Auto)
      if(this.available){
        EtaTextButton({controlId:'pang-answer-export-choose',fill:true,primary:true,
          text:$r('app.string.pang_markdown_export_choose'),onAction:()=>{
            this.controller?.close();
            this.choose();
          }})
      }
      EtaTextButton({controlId:'pang-answer-export-cancel',fill:true,
        text:this.available?$r('app.string.action_cancel'):$r('app.string.action_close'),
        onAction:()=>{this.controller?.close();}})
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:$r('app.string.pang_markdown_export_title'),content:()=>{this.actions();}})
      .margin(S.Dp24)
  }
}
