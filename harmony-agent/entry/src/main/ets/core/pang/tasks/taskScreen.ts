// Ported from config/KeepScreenOnMode.kt and SettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {ProfileStorage} from '../../profiles';

export type KeepScreenMode='off'|'foreground'|'all';
export const keepScreenModes:KeepScreenMode[]=['off','foreground','all'];
export function keepScreenMode(value:string):KeepScreenMode{
  return value==='all'||value==='off'?value:'foreground';
}
export function shouldKeepOn(mode:KeepScreenMode,visible:boolean,chat:boolean,scheduled:boolean):boolean{
  return visible&&mode!=='off'&&(chat||mode==='all'&&scheduled);
}

// Only the active application window can be held on. Never wake a sleeping
// device or keep a hidden window on. Serial writes ensure late replies from the
// window service cannot leave it held on after cancellation or backgrounding.
export class TaskScreen {
  mode:KeepScreenMode='foreground';
  busy=false;
  failed=false;
  private visible=true;
  private chat=false;
  private scheduled=false;
  private desired=false;
  private applied=false;
  private pending=Promise.resolve();
  private listeners=new Set<()=>void>();
  constructor(private storage:ProfileStorage,private apply:(enabled:boolean)=>Promise<void>,
    private log:(stage:string)=>void=()=>{}){}
  observe(fn:()=>void):()=>void{this.listeners.add(fn);fn();return ()=>{this.listeners.delete(fn);};}
  private changed():void{for(const listener of this.listeners)listener();}
  async load():Promise<void>{
    try{this.mode=keepScreenMode(await this.storage.read());}
    catch(_){this.log('screen.mode.load');this.mode='off';this.failed=true;}
    this.sync();this.changed();
  }
  async choose(mode:KeepScreenMode):Promise<void>{
    if(this.busy||!keepScreenModes.includes(mode))return;
    this.busy=true;this.failed=false;this.changed();
    try{
      await this.storage.write(mode);
      this.mode=mode;this.sync(true);await this.pending;
    }catch(_){this.log('screen.mode.save');this.failed=true;}
    finally{this.busy=false;this.changed();}
  }
  foreground(visible:boolean):void{this.visible=visible;this.sync(true);}
  active(chat:boolean,scheduled:boolean):void{
    if(this.chat===chat&&this.scheduled===scheduled)return;
    this.chat=chat;this.scheduled=scheduled;this.sync(true);
  }
  flush():Promise<void>{return this.pending;}
  private sync(retry:boolean=false):void{
    const next=shouldKeepOn(this.mode,this.visible,this.chat,this.scheduled);
    if(next===this.desired&&(!retry||next===this.applied))return;
    this.desired=next;
    this.pending=this.pending.then(async()=>{
      if(this.desired!==next||this.applied===next)return;
      try{await this.apply(next);this.applied=next;}
      catch(_){
        this.log(next?'screen.window.hold':'screen.window.release');this.failed=true;this.changed();
        if(!next){
          try{await this.apply(false);this.applied=false;}catch(_){this.log('screen.window.retry');}
        }
      }
    });
  }
}
