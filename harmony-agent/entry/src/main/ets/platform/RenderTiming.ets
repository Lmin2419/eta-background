// Ported from ui/components/EtaRenderDiagnostics.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { display, FrameCallback, UIContext } from '@kit.ArkUI';
import { deviceInfo, systemDateTime } from '@kit.BasicServicesKit';
import { FrameWindow, FrameWindowStats } from '../core/diagnostic/renderMetrics';

// API 20 does not publish Android's TOTAL_DURATION or GPU_DURATION.
// Measure only work from the frame callback to ArkUI's willDraw event.
// A single monotonic clock is used at both ends, even on variable-rate panels.
function activeNs():number{
  const value=systemDateTime.getUptime(systemDateTime.TimeType.ACTIVE,true);
  if(!Number.isFinite(value)||value<0)throw Error('Invalid frame timestamp');
  return value;
}
export function renderDevice():string{
  // A simulator or unavailable device profile must not prevent copying real timing data.
  try{
    const product=[deviceInfo.manufacture,deviceInfo.productModel].filter((s:string)=>!!s?.trim()).join(' ');
    const os=deviceInfo.osFullName?.trim()||'HarmonyOS';
    const api=deviceInfo.sdkApiVersion;
    return (product?product+' · ':'')+os+(Number.isInteger(api)&&api>0?' (API '+api+')':'');
  }catch(_){return 'HarmonyOS';}
}

export class RenderTiming extends FrameCallback {
  private window:FrameWindow=new FrameWindow();
  private live:boolean=false;
  private registered:boolean=false;
  private begin:number=-1;
  private refreshed:number=-1;
  private ui:UIContext;
  private update:(hz:number,stats:FrameWindowStats)=>void;
  private failed:(stage:string)=>void;
  private draw:()=>void=()=>{
    if(!this.live||this.begin<0)return;
    try{
      const end=activeNs();
      if(end<this.begin||end<this.refreshed)throw Error('Clock moved backwards');
      this.window.add(end,end-this.begin);
      this.begin=-1;
      if(this.refreshed<0||end-this.refreshed>=250000000){
        const hz=display.getDefaultDisplaySync().refreshRate;
        if(!Number.isFinite(hz)||hz<=0){this.stop();this.failed('render refresh rate');return;}
        this.refreshed=end;
        this.update(Math.round(hz),this.window.stats(1e9/hz,end));
      }
    }catch(_){this.stop();this.failed('render draw read');}
  };
  constructor(ui:UIContext,update:(hz:number,stats:FrameWindowStats)=>void,failed:(stage:string)=>void){
    super();this.ui=ui;this.update=update;this.failed=failed;
  }
  start():void{
    if(this.live)return;
    this.live=true;
    try{
      this.ui.getUIObserver().on('willDraw',this.draw);
      this.registered=true;
      this.ui.postFrameCallback(this);
    }catch(_){this.stop();this.failed('render subscribe');}
  }
  onFrame(timestamp:number):void{
    if(!this.live)return;
    try{
      this.begin=activeNs();
      this.ui.postFrameCallback(this);
    }catch(_){this.stop();this.failed('render frame start');}
  }
  stop():void{
    this.live=false;
    if(!this.registered)return;
    this.registered=false;
    try{this.ui.getUIObserver().off('willDraw',this.draw);}
    catch(_){this.failed('render unsubscribe');}
  }
}
