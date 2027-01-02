// Ported from ui/app/ModelIssueCard37.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { copyEtaText } from '../../../platform/EtaTextActions';
import { EtaDialogContent } from '../../eta/components/EtaDialogs';
import { EtaTextButton } from '../../eta/components/EtaControls';

@CustomDialog
export struct ModelIssueDetails {
  controller?:CustomDialogController;
  @Prop heading:string='';
  @Prop details:string='';
  @Prop configure:boolean=false;
  @Prop review:boolean=false;
  perform?:()=>void;

  @Builder private body(){
    Column({space:8}){
      Scroll(){
        Text(this.details||$r('app.string.failure_no_details')).width('100%').fontSize(14).fontColor($r('app.color.miuix_on_surface_secondary'))
          .id('chat-issue-safe-details').copyOption(CopyOptions.LocalDevice)
      }.width('100%').constraintSize({maxHeight:'40%'})
      if(this.details){
        EtaTextButton({controlId:'chat-issue-copy',text:$r('app.string.refine37_copy'),fill:true,onAction:()=>{
          const ui=this.getUIContext();
          void copyEtaText(this.details).catch(()=>{ui.getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});});
          this.controller?.close();
        }})
      }else{
        EtaTextButton({controlId:'chat-issue-close',text:$r('app.string.action_close'),
          onAction:():void=>{this.controller?.close();}})
      }
      if(this.perform){
        EtaTextButton({controlId:'chat-issue-action',fill:true,primary:true,
          text:this.configure?$r('app.string.refine37_config'):this.review?$r('app.string.refine37_continue'):$r('app.string.action_retry'),
          onAction:()=>{this.controller?.close();this.perform?.();}})
      }
    }.width('100%')
  }
  build(){
    EtaDialogContent({title:this.heading,content:()=>{this.body();}}).margin(24)
  }
}
