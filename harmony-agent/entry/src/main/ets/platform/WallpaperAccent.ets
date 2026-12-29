// Ported from EtaGlow.systemAccent, ui/theme/EtaGlow.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import wallpaper from '@ohos.wallpaper';

// Only query the system's public color swatches. Do not request permission
// to read a wallpaper bitmap. Unsupported devices simply lack this choice.
export class WallpaperAccent {
  private session:number=0;
  private generation:number=0;
  private changed:(value:number)=>void=()=>{};
  private failed:(step:string)=>void=()=>{};
  private accept(colors:wallpaper.RgbaColor[]):void {
    const color=colors?.[0];
    if(!color||![color.red,color.green,color.blue].every((v:number)=>Number.isInteger(v)&&v>=0&&v<=255)){
      this.failed('wallpaper.empty');return;
    }
    this.changed(0xff000000+color.red*65536+color.green*256+color.blue);
  }
  private listener:((colors:wallpaper.RgbaColor[],type:wallpaper.WallpaperType)=>void)|undefined;
  async start(changed:(value:number)=>void,failed:(step:string)=>void):Promise<void>{
    this.stop();
    this.changed=changed;this.failed=failed;
    const session=this.session;
    try{if(!canIUse('SystemCapability.MiscServices.Wallpaper'))return;}
    catch(_){failed('wallpaper.capability');return;}
    const ticket=++this.generation;
    const listener=(colors:wallpaper.RgbaColor[],type:wallpaper.WallpaperType):void=>{
      if(this.session!==session||type!==wallpaper.WallpaperType.WALLPAPER_SYSTEM)return;
      this.generation++;
      this.accept(colors);
    };
    try{wallpaper.on('colorChange',listener);this.listener=listener;}
    catch(_){failed('wallpaper.subscribe');}
    try{
      const colors=await wallpaper.getColors(wallpaper.WallpaperType.WALLPAPER_SYSTEM);
      if(ticket===this.generation)this.accept(colors);
    }catch(_){if(ticket===this.generation)failed('wallpaper.read');}
  }
  stop():void{
    this.session++;this.generation++;
    const listener=this.listener;
    this.listener=undefined;
    if(!listener)return;
    try{wallpaper.off('colorChange',listener);}catch(_){this.failed('wallpaper.unsubscribe');}
  }
}
