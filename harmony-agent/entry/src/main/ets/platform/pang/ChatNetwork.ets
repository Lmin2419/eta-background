// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { connection } from '@kit.NetworkKit';
import { BusinessError, commonEventManager } from '@kit.BasicServicesKit';
import { NetworkAvailability, WaitingLookup } from '../../core/pang/chat/network';

export class ChatNetwork implements NetworkAvailability {
  private listeners:Set<()=>void>=new Set<()=>void>();
  private watcher?:commonEventManager.CommonEventSubscriber;
  private lookup:WaitingLookup=new WaitingLookup(async(host:string):Promise<boolean>=>{
    const addresses=await connection.getAddressesByName(host);
    return addresses.some(row=>!!row.address);
  });
  check(host:string):Promise<boolean>{return this.lookup.check(host);}
  resume():void{this.listeners.forEach(next=>next());}
  observe(listener:()=>void):()=>void{
    this.listeners.add(listener);
    if(!this.watcher){
      // A system change is only a hint to recheck an existing, visible
      // waiting turn. A broadcast cannot send, confirm or choose an endpoint.
      try{
        const event=commonEventManager.Support.COMMON_EVENT_CONNECTIVITY_CHANGE;
        const link=commonEventManager.createSubscriberSync({events:[event]});
        this.watcher=link;
        commonEventManager.subscribe(link,(error:BusinessError,data:commonEventManager.CommonEventData):void=>{
          if(this.watcher===link&&!error&&data.event===event)this.resume();
        });
      }catch(_){this.release();}
    }
    return ()=>{
      this.listeners.delete(listener);
      if(!this.listeners.size)this.release();
    };
  }
  private release():void{
    const link=this.watcher;this.watcher=undefined;
    if(link)try{commonEventManager.unsubscribe(link,()=>{});}catch(_){}
  }
}
