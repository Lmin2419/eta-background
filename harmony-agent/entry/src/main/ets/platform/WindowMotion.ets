// One callback per ArkUI window, shared by visible running controls.
import { UIContext } from '@kit.ArkUI';
import settings from '@ohos.settings';
import { MotionFrame, WindowMotion } from '../core/eta/windowMotion';
import { EtaFrameLoop } from './EtaFrameLoop';

const sources=new Map<number,WindowFrames>();
let foreground=true;
class WindowFrames {
  readonly motion:WindowMotion=new WindowMotion();
  private loop:EtaFrameLoop;
  private ui:UIContext;
  private generation:number=0;
  constructor(ui:UIContext){
    this.ui=ui;
    this.loop=new EtaFrameLoop(ui,(seconds:number):boolean=>{
      this.motion.advance(seconds);
      return this.motion.active;
    });
    this.resume(foreground);
  }
  refresh():void{
    if(this.motion.active)this.loop.start();
    else this.loop.stop();
  }
  resume(active:boolean):void{
    this.motion.foregroundChanged(active);
    this.refresh();
    const generation=++this.generation;
    if(active)this.readScale(generation).catch(()=>{});
  }
  private async readScale(generation:number):Promise<void>{
    const context=this.ui.getHostContext();
    if(!context)return;
    const value=await settings.getValue(context,settings.display.ANIMATOR_DURATION_SCALE);
    if(!value||!value.trim()||generation!==this.generation||this.motion.empty)return;
    this.motion.setScale(Number(value));
    this.refresh();
  }
}

export function motionForeground(active:boolean):void{
  foreground=active;
  elapsedClocks.forEach((clock:VisibleSeconds)=>clock.resume(active));
  sources.forEach((source:WindowFrames)=>source.resume(active));
}

export class VisibleMotion {
  private unsubscribe:(()=>void)|undefined=undefined;
  setVisible(ui:UIContext,visible:boolean,listener:MotionFrame,smooth:boolean=false):void{
    if(!visible){this.stop();return;}
    if(this.unsubscribe)return;
    let key=0;
    try{key=ui.getWindowId()??0;}catch(_){/* Earlier SDK, single application window. */}
    const source=sources.get(key)??new WindowFrames(ui);
    sources.set(key,source);
    source.motion.subscribe(listener,smooth);
    source.refresh();
    this.unsubscribe=()=>{
      source.motion.remove(listener);
      if(source.motion.empty){
        source.resume(false);
        if(sources.get(key)===source)sources.delete(key);
      }
    };
  }
  stop():void{
    this.unsubscribe?.();
    this.unsubscribe=undefined;
  }
}

// Elapsed time is information, so keep it up to date even at animation scale 0.
const elapsedClocks=new Set<VisibleSeconds>();
export class VisibleSeconds {
  private tick:(()=>void)|undefined=undefined;
  private handle:number=-1;
  setVisible(visible:boolean,callback:()=>void):void{
    if(!visible){this.stop();return;}
    this.tick=callback;
    elapsedClocks.add(this);
    this.resume(foreground);
  }
  resume(active:boolean):void{
    if(this.handle>=0)clearInterval(this.handle);
    this.handle=-1;
    if(!active||!this.tick)return;
    this.tick();
    this.handle=setInterval(()=>{this.tick?.();},1000);
  }
  stop():void{
    elapsedClocks.delete(this);
    this.resume(false);
    this.tick=undefined;
  }
}
