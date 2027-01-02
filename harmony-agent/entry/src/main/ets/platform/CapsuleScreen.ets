// Ported from agent/overlay/OverlayVisibility.kt and DesktopLinkService.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BusinessError, commonEventManager, power, screenLock } from '@kit.BasicServicesKit';

const KEY='pangTaskCapsulesVisible';

// Screen-on does not imply unlock. This adapter changes only in-app surfaces.
// It never pauses, cancels or acknowledges a run or its system notification.
export class CapsuleScreen {
  private foreground=false;
  private generation=0;
  private closed=false;
  private subscription:commonEventManager.CommonEventSubscriber|undefined=undefined;
  private hide():void{
    this.generation++;
    AppStorage.setOrCreate(KEY,false);
  }
  private async check():Promise<void>{
    if(!this.foreground||this.closed)return;
    const ticket=++this.generation;
    let unlocked=false;
    try{unlocked=(await screenLock.isScreenLocked())===false&&power.isActive()===true;}catch(_){unlocked=false;}
    if(ticket===this.generation&&!this.closed)AppStorage.setOrCreate(KEY,unlocked);
  }
  private async listen():Promise<void>{
    const events:string[]=[
      commonEventManager.Support.COMMON_EVENT_SCREEN_OFF,commonEventManager.Support.COMMON_EVENT_SCREEN_ON,
      commonEventManager.Support.COMMON_EVENT_SCREEN_LOCKED,commonEventManager.Support.COMMON_EVENT_SCREEN_UNLOCKED
    ];
    const subscriber=await commonEventManager.createSubscriber({events:events});
    if(this.closed)return;
    this.subscription=subscriber;
    commonEventManager.subscribe(subscriber,(error:BusinessError,data:commonEventManager.CommonEventData):void=>{
      if(this.closed||subscriber!==this.subscription)return;
      if(error||!data||data.event===commonEventManager.Support.COMMON_EVENT_SCREEN_LOCKED||
        data.event===commonEventManager.Support.COMMON_EVENT_SCREEN_OFF){
        this.hide();return;
      }
      // Recheck actual power and keyguard status even on an unlock broadcast.
      void this.check();
    });
    await this.check();
  }
  start():void{
    this.hide();
    this.listen().catch(()=>console.warn('Task screen subscription unavailable'));
  }
  resume(active:boolean):void{
    if(this.closed)return;
    this.foreground=active;
    if(active)void this.check();
    else this.hide();
  }
  close():void{
    this.closed=true;
    this.generation++;
    const subscription=this.subscription;
    this.subscription=undefined;
    if(subscription){
      try{commonEventManager.unsubscribe(subscription);}catch(_){console.warn('Task screen subscription cleanup unavailable');}
    }
  }
}
