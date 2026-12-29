// Ported from ui/components/PendingReplyIndicator.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PendingReplyClock } from '../../../core/pang/chat/pendingReply';
import { EtaComponentSizes as S } from '../../../core/eta/tokens';
import { systemDateTime } from '@kit.BasicServicesKit';
const waits=new PendingReplyClock();
@Component
export struct PendingReplyIndicator {
  @Prop @Watch('start') identity:string='';
  @State private visible:boolean=false;
  private timer:number=-1;
  aboutToAppear():void{this.start();}
  aboutToDisappear():void{clearTimeout(this.timer);}
  private start():void{
    clearTimeout(this.timer);
    const id=this.identity;
    let now=Date.now();
    try{now=systemDateTime.getUptime(systemDateTime.TimeType.STARTUP)||now;}catch(_){}
    const delay=waits.delay(id,now);
    this.visible=delay===0;
    if(delay)this.timer=setTimeout(()=>{if(this.identity===id)this.visible=true;},delay);
  }
  build(){
    Row(){
      if(this.visible){Image($r('app.media.pang_paw')).width(S.Dp22).height(S.Dp22).objectFit(ImageFit.Contain)}
    }.width('100%').constraintSize({minHeight:S.Dp24}).padding({left:S.Dp20,right:S.Dp20})
      .id('pending_reply').accessibilityLevel('yes').accessibilityText($r('app.string.chat_waiting_reply'))
  }
}
