// Ported from CopyButton in ui/markdown/MarkdownContent.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S, EtaMarkdownDefaults as M } from '../../../core/eta/tokens';
import { PangTypography } from '../../../core/eta/pangTokens';
import { copyEtaText } from '../../../platform/EtaTextActions';

@Component
export struct PangCodeCopyButton {
  @Prop text:string='';
  @Prop started:boolean=false;
  @State private copied:boolean=false;
  private timer:number=-1;
  aboutToDisappear():void {clearTimeout(this.timer);}
  private ready():boolean {return this.started&&this.text.trim().length>0;}
  private copy():void {
    if(!this.ready())return;
    // Only this explicit button copies the full inert source to the local clipboard.
    void copyEtaText(this.text).then(()=>{
      this.copied=true;clearTimeout(this.timer);
      this.timer=setTimeout(()=>{this.copied=false;},M.CopyResetMs);
    }).catch(()=>{this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});});
  }
  build(){
    Button({type:ButtonType.Normal}){
      Row({space:S.Dp4}){
        Image(this.copied?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_content_copy'))
          .width(S.Dp14).height(S.Dp14).fillColor(this.copied?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
        Text(this.copied?$r('app.string.copy_copied'):$r('app.string.ui_copy_4edd1d'))
          .fontSize(PangTypography.Caption).fontColor(this.copied?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary'))
      }.alignItems(VerticalAlign.Center)
    }.constraintSize({minWidth:S.Dp48,minHeight:S.Dp48}).padding({left:S.Dp8,right:S.Dp8})
      .backgroundColor($r('app.color.eta_transparent')).enabled(this.ready()).opacity(this.ready()?1:0)
      .accessibilityLevel(this.ready()?'auto':'no')
      .accessibilityText(this.copied?$r('app.string.copy_copied'):$r('app.string.copy_code'))
      .onClick(()=>this.copy())
  }
}
