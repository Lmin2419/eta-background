// SteppedAnimationClock.kt and StatusRing.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type MotionFrame=(millis:number|null)=>void;
const step=1000/30;
export class WindowMotion {
  private listeners=new Map<MotionFrame,boolean>();
  private elapsed=0;
  private remainder=0;
  private foreground=true;
  private scale=1;

  get active():boolean{return this.foreground&&this.scale>0&&this.listeners.size>0;}
  get empty():boolean{return this.listeners.size===0;}
  subscribe(listener:MotionFrame,smooth:boolean):void{
    this.listeners.set(listener,smooth);
    listener(this.scale>0?this.elapsed:null);
  }
  remove(listener:MotionFrame):void{this.listeners.delete(listener);}
  foregroundChanged(active:boolean):void{this.foreground=active;}
  setScale(scale:number):void{
    if(!Number.isFinite(scale)||scale<0||scale===this.scale)return;
    this.scale=scale;
    this.listeners.forEach((_smooth,listener)=>listener(scale>0?this.elapsed:null));
  }
  advance(seconds:number):void{
    if(!this.active||!Number.isFinite(seconds)||seconds<=0)return;
    const delta=seconds*1000;
    this.elapsed+=delta/this.scale;
    this.remainder+=delta;
    const publish=this.remainder+1e-7>=step;
    if(publish)this.remainder=Math.max(0,this.remainder-Math.floor((this.remainder+1e-7)/step)*step);
    this.listeners.forEach((smooth,listener)=>{
      if(smooth||publish)listener(this.elapsed);
    });
  }
}
export function breath(millis:number|null,halfPeriod:number,linear=false):number{
  if(millis===null)return 1;
  const phase=millis%(halfPeriod*2)/halfPeriod;
  return linear?1-Math.abs(phase-1):(1-Math.cos(phase*Math.PI))/2;
}
