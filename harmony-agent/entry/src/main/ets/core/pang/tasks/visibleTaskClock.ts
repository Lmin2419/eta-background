// Ported from ui/components/VisibleClock.kt and ui/screens/tasks/TasksScreen.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
type Listener=(wallMs:number,elapsedMs:number)=>void;
type Pulse=(wake:()=>void)=>()=>void;
function everySecond(wake:()=>void):()=>void{
  const timer=setInterval(wake,1000);
  return ()=>clearInterval(timer);
}

/** A single foreground pulse per shell. Desktop wire times are wall times,
 * local run durations use uptime and are independent of device clock edits. */
export class VisibleTaskClock{
  private listeners=new Set<Listener>();
  private cancel? :()=>void;
  private active=true;
  private generation=0;
  constructor(private elapsed:()=>number=Date.now,private wall:()=>number=Date.now,private every:Pulse=everySecond){}
  observe(listener:Listener):()=>void{
    this.listeners.add(listener);
    if(this.active)listener(this.wall(),this.elapsed());
    this.refresh();
    return ()=>{this.listeners.delete(listener);this.refresh();};
  }
  foreground(visible:boolean):void{
    if(this.active===visible)return;
    this.active=visible;
    if(visible&&this.listeners.size)this.tick();
    this.refresh();
  }
  private tick():void{
    const wall=this.wall(),elapsed=this.elapsed();
    for(const listener of this.listeners)listener(wall,elapsed);
  }
  private refresh():void{
    if(!this.active||!this.listeners.size){
      this.generation++;this.cancel?.();this.cancel=undefined;
    }else if(!this.cancel){
      const generation=++this.generation;
      this.cancel=this.every(()=>{if(generation===this.generation)this.tick();});
    }
  }
}
export function taskElapsed(started:number,now:number):string{
  const seconds=Math.floor(Math.max(0,now-started)/1000);
  return Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0');
}
