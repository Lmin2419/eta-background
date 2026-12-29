// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LengthMetrics } from '@kit.ArkUI';
import { FoundationController } from '../../../core/foundation/controller';

@Component
export struct WaitingForNetwork {
  controller?:FoundationController;
  @Prop @Watch('refresh') owner:string='';
  @Prop @Watch('refresh') marker:string='';
  @Prop enabledAction:boolean=false;
  @State private online:boolean=false;
  @State private checking:boolean=false;
  @State private checkFailed:boolean=false;
  private checkRequested:boolean=false;
  private disconnect?:()=>void;
  private generation:number=0;
  private refresh():void{
    const port=this.controller?.ports.network;
    if(!port?.check){this.online=port?.online?.()??true;return;}
    const version=++this.generation;
    this.checking=true;
    this.controller?.checkWaiting(this.owner,this.marker).then((available:boolean)=>{
      if(this.generation!==version)return;
      this.checking=false;this.online=available;
      this.checkFailed=!available&&(this.checkFailed||this.checkRequested);this.checkRequested=false;
    });
  }
  aboutToAppear():void{
    this.disconnect=this.controller?.ports.network?.observe(()=>{this.refresh();});
    this.refresh();
  }
  aboutToDisappear():void{this.generation++;this.disconnect?.();this.disconnect=undefined;}
  build(){
    Column(){
      Text(this.online?(this.controller?.ports.network?.check?$r('app.string.chat50_check_send'):$r('app.string.refine37_send_question')):
        $r('app.string.refine37_wait_net'))
        .id('chat-wait-status').fontSize(16).fontColor($r('app.color.pang_text_primary'))
      if(!this.online&&this.checkFailed){
        Text($r('app.string.chat50_problem')).fontSize(14).fontColor($r('app.color.pang_text_secondary'))
      }
      Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(8),cross:LengthMetrics.vp(6)}}){
        Button($r('app.string.refine37_send')).constraintSize({minHeight:44}).padding({left:16,right:16,top:10,bottom:10}).fontSize(15)
          .id('chat-confirm-waiting').enabled(this.enabledAction&&this.online&&!this.checking)
          .onClick(()=>{
            if(!this.online||this.checking)return;
            this.controller?.confirmWaiting(this.owner,this.marker).then(()=>{if(this.disconnect)this.refresh();});
          })
        if(!this.online&&this.controller?.ports.network?.check){
          Button($r('app.string.chat50_recheck')).constraintSize({minHeight:44}).fontSize(15)
            .id('chat-check-waiting').enabled(this.enabledAction&&!this.checking).onClick(()=>{this.checkRequested=true;this.refresh();})
        }
      }.width('100%')
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
}
