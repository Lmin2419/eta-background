// Ported from ui/components/EtaPullRefresh.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const pullRefreshThreshold=72;
export class PullRefreshGesture {
  private y:number|null=null;
  private distance=0;
  private active=false;
  start(y:number):void{this.distance=0;this.y=this.active?null:y;}
  get progress():number{return this.distance/pullRefreshThreshold;}
  move(y:number,top:boolean):boolean{
    if(this.y===null||this.active)return false;
    const amount=y-this.y;
    this.y=y;
    const before=this.progress;
    // The child list consumes the first part of a drag until it reaches its top.
    if(amount<0)this.distance=Math.max(0,this.distance+amount);
    else if(top)this.distance+=amount*(this.distance>pullRefreshThreshold?0.25:0.5);
    return before<1&&this.progress>=1;
  }
  release(cancelled:boolean):boolean{
    const ready=!cancelled&&this.progress>=1&&!this.active;
    this.distance=0;this.y=null;
    if(ready)this.active=true;
    return ready;
  }
  finished():void{this.active=false;}
}
