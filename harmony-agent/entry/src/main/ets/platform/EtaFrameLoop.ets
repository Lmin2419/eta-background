// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/StreamingMarkdown.kt,
// ui/components/AgentChatBody.kt withFrameNanos loops @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UIContext, FrameCallback } from '@kit.ArkUI';
import { FrameFallback, FrameFallbackTimers } from '../core/eta/frameFallback';
export class EtaFrameLoop extends FrameCallback {
  private active: boolean = false;
  private pending: boolean = false;
  private last: number = 0;
  private context:UIContext;
  private tick:(seconds:number)=>boolean;
  private fallback:FrameFallback;
  constructor(context:UIContext,tick:(seconds:number)=>boolean){
    super();
    this.context=context;
    this.tick=tick;
    const timers:FrameFallbackTimers={
      setTimeout:(handler:()=>void,delayMs:number):number=>setTimeout(handler,delayMs),
      clearTimeout:(id:number):void=>clearTimeout(id),
      now:():number=>Date.now(),
    };
    this.fallback=new FrameFallback(timers,(seconds:number):boolean=>{
      // A resumed frame must not advance by time the timer already rendered.
      this.last=0;
      if(!this.active||!this.tick(seconds))this.stop();
      return this.active;
    });
  }
  start():void {
    this.active=true;
    this.fallback.start();
    if(this.pending)return;
    this.pending=true;
    try{this.context.postFrameCallback(this);}
    catch(_){
      // A window can detach between a state update and callback registration.
      // Keep the timer alive and let the next start retry the real clock.
      this.pending=false;
    }
  }
  stop():void {this.active=false;this.last=0;this.fallback.stop();}
  onFrame(nanos:number):void {
    this.pending=false;
    if(!this.active||!Number.isFinite(nanos)||nanos<0)return;
    this.fallback.onFrame();
    const elapsed=this.last===0?0:Math.max(0,(nanos-this.last)/1e9);
    this.last=nanos;
    if(this.tick(elapsed)&&this.active)this.start();else this.stop();
  }
}
