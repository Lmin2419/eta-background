// Ported from ui/components/PendingReplyIndicator.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AgentChatMessageUi } from '../../eta/model/conversation';
/** The renderer projects a single empty streaming thought until the first real
 * delta. A tool or reasoning group owns its own busy state. */
export function pendingReplyId(active:boolean,messages:readonly AgentChatMessageUi[]):string{
  if(!active||messages.length!==1)return '';
  const message=messages[0];
  return message.kind==='thinking'&&message.isStreaming&&!message.content?message.id:'';
}
export class PendingReplyClock{
  private starts=new Map<string,number>();
  delay(id:string,now:number):number{
    const start=this.starts.get(id)??now;
    this.starts.set(id,start);
    // PendingReplyClock.MaxEntries on Android. Eviction only discards the animation start time.
    while(this.starts.size>32)this.starts.delete(this.starts.keys().next().value!);
    return Math.max(0,300-Math.max(0,now-start));
  }
}
