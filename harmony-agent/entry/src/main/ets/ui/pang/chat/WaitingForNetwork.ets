// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';

@Component
export struct WaitingForNetwork {
  controller?:FoundationController;
  @Prop owner:string='';
  @Prop marker:string='';
  @Prop enabledAction:boolean=false;
  @State private online:boolean=false;
  private disconnect?:()=>void;
  private refresh=():void=>{this.online=this.controller?.ports.network?.online()??true;};
  aboutToAppear():void{
    this.disconnect=this.controller?.ports.network?.observe(this.refresh);
    this.refresh();
  }
  aboutToDisappear():void{this.disconnect?.();this.disconnect=undefined;}
  build(){
    Column(){
      Text(this.online?$r('app.string.refine37_send_question'):$r('app.string.refine37_wait_net'))
        .id('chat-wait-status').fontSize(16).fontColor($r('app.color.pang_text_primary'))
      Button($r('app.string.refine37_send')).constraintSize({minHeight:44}).padding({left:16,right:16,top:10,bottom:10}).fontSize(15)
        .id('chat-confirm-waiting').enabled(this.enabledAction&&this.online)
        .onClick(()=>{this.refresh();if(this.online)void this.controller?.confirmWaiting(this.owner,this.marker);})
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
