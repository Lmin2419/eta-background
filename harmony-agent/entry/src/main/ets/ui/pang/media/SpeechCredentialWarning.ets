// SpeechSettingsStore.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { SpeechCredentialsLost } from '../../../core/speech/cloudSpeech';
import { EtaTextButton } from '../../eta/components/EtaControls';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { PangSpacing as G, PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct SpeechCredentialWarning {
  controller?:FoundationController;
  failure?:SpeechCredentialsLost;
  retry:()=>Promise<void>=async()=>{};
  @State private showing:boolean=false;
  @State private busy:boolean=false;
  @State private failed:boolean=false;
  private async reload(recover:boolean):Promise<void>{
    if(this.busy)return;
    this.busy=true;this.failed=false;
    try{
      if(recover){
        const store=this.controller?.ports.cloudSpeech;
        if(!this.showing||!this.failure||!store)return;
        await store.recover(this.failure);
        this.showing=false;
      }
      await this.retry();
    }catch(_){
      this.controller?.log('storage','speech.credentials.recover');
      this.failed=true;
    }finally{this.busy=false;}
  }
  @Builder private confirm(){
    Column({space:G.Lg}){
      Text($r('app.string.pang_speech_replace')).fontSize(T.Headline).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.pang_speech_replace_confirm')).fontSize(T.Body).width('100%')
        .fontColor($r('app.color.pang_text_secondary')).id('speech-credentials-explain')
      if(this.failed){
        Text($r('app.string.speech_save_retry')).fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))
      }
      MiuixDialogActions({cancelId:'speech-credentials-cancel',confirmId:'speech-credentials-confirm',
        confirmText:$r('app.string.pang_speech_replace'),confirmEnabled:!this.busy,cancelEnabled:!this.busy,
        destructive:true,onCancel:()=>{this.showing=false;},onConfirm:()=>{void this.reload(true);}})
    }.width('100%').padding(G.Xl).backgroundColor($r('app.color.pang_surface'))
  }
  build(){
    Column({space:G.Md}){
      Text(this.failure?$r('app.string.speech_credentials_lost'):$r('app.string.speech_load_failed'))
        .fontSize(T.Footnote).fontColor($r('app.color.pang_danger')).width('100%').id('speech-credentials-problem')
      Row({space:G.Sm}){
        EtaTextButton({controlId:'speech-credentials-retry',text:$r('app.string.action_retry'),
          isEnabled:!this.busy,onAction:()=>{void this.reload(false);}})
        if(this.failure){
          EtaTextButton({controlId:'speech-credentials-reset',text:$r('app.string.pang_speech_replace'),
            isEnabled:!this.busy,onAction:()=>{this.failed=false;this.showing=true;}})
        }
      }.width('100%')
    }.width('100%').padding(G.Lg)
      .bindSheet($$this.showing,this.confirm,{height:SheetSize.FIT_CONTENT,showClose:false})
  }
}
