// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownInline.kt @ bc970716 (explicit confirmation adaptation).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// User sees the full destination before requesting a system web handoff.
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../components/EtaControls';
import { EtaDialogContent,MiuixDialogActions } from '../components/EtaDialogs';

@CustomDialog
export struct MarkdownWebLinkDialog{
  controller?:CustomDialogController;
  @Prop destination:string='';
  @Prop externalApp:boolean=false;
  onCancel:()=>void=()=>{};
  onConfirm:()=>void=()=>{};
  @Builder private body(){
    Scroll(){
      Text(this.destination).id('pang-markdown-link-destination').width('100%').fontSize(F.Body2)
        .fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
        .wordBreak(WordBreak.BREAK_WORD)
    }.width('100%').constraintSize({maxHeight:S.Dp248}).scrollBar(BarState.Auto)
    MiuixDialogActions({confirmId:'pang-markdown-link-open',cancelId:'pang-markdown-link-cancel',
      confirmText:$r('app.string.action_open'),onCancel:this.onCancel,onConfirm:this.onConfirm}).margin({top:S.Dp16})
  }
  build(){
    EtaDialogContent({title:this.externalApp?$r('app.string.action_open'):$r('app.string.browser_open_external'),content:()=>{this.body();}}).margin(S.Dp24)
  }
}

@CustomDialog
export struct MarkdownWebLinkFailureDialog {
  controller?:CustomDialogController;
  onClose:()=>void=()=>{};
  @Builder private body(){
    EtaTextButton({controlId:'pang-markdown-link-failure-close',text:$r('app.string.action_close'),
      fill:true,onAction:this.onClose})
  }
  build(){
    EtaDialogContent({title:$r('app.string.search_open_failed'),content:()=>{this.body();}}).margin(S.Dp24)
  }
}
