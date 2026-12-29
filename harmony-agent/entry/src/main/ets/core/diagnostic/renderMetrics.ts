// Ported from ui/components/EtaRenderDiagnostics.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

export interface FrameWindowStats {frames:number;late:number;avgMs:number;maxMs:number}
interface RenderSample {end:number;duration:number}
export class FrameWindow {
  private samples:RenderSample[]=[];
  constructor(private readonly windowMs:number=2000){}
  private trim(end:number):void{
    while(this.samples.length&&end-this.samples[0].end>this.windowMs*1e6)this.samples.shift();
  }
  add(end:number,duration:number):void{
    if(!Number.isFinite(end)||!Number.isFinite(duration)||end<0||duration<0)return;
    if(this.samples.length&&end<this.samples[this.samples.length-1].end)this.samples=[];
    this.samples.push({end,duration});
    this.trim(end);
  }
  stats(periodNs:number,end?:number):FrameWindowStats{
    if(end!==undefined)this.trim(end);
    let total=0,max=0,late=0;
    for(const sample of this.samples){
      if(sample.duration>periodNs)late++;
      total+=sample.duration;
      max=Math.max(max,sample.duration);
    }
    const frames=this.samples.length;
    return {frames,late,avgMs:frames?total/frames/1e6:0,maxMs:max/1e6};
  }
}

// The ArkUI top bar supplies a backdrop only in its gaussian mode.
// Keep this out of reactive UI state. Opening and closing pages must not
// invalidate the workspace while the statistics strip is hidden.
export class RenderSources {
  private counts=new Map<string,number>();
  attach(key:string):()=>void{
    this.counts.set(key,(this.counts.get(key)??0)+1);
    let active=true;
    return ()=>{
      if(!active)return;
      active=false;
      const next=(this.counts.get(key)??1)-1;
      if(next>0)this.counts.set(key,next);else this.counts.delete(key);
    };
  }
  total():number{return Array.from(this.counts.values()).reduce((sum,n)=>sum+n,0);}
  summary():string{
    return Array.from(this.counts.keys()).sort().map(key=>{
      const n=this.counts.get(key)??0;
      return n>1?key+'×'+n:key;
    }).join('、');
  }
}
export const renderSources=new RenderSources();

export interface RenderSubscription {start():void;stop():void}
export type RenderFactory=(update:(hz:number,stats:FrameWindowStats)=>void,failed:(stage:string)=>void)=>RenderSubscription;
