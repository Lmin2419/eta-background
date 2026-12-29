// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { connection } from '@kit.NetworkKit';
import { NetworkAvailability } from '../../core/pang/chat/network';

export class ChatNetwork implements NetworkAvailability {
  private listeners:Set<()=>void>=new Set<()=>void>();
  private watcher?:connection.NetConnection;
  online():boolean{
    // As on Android, failure to query connectivity is not proof of an outage.
    try{return connection.hasDefaultNetSync();}catch(_){return true;}
  }
  observe(listener:()=>void):()=>void{
    this.listeners.add(listener);
    if(!this.watcher){
      try{
        const link=connection.createNetConnection();
        const update=():void=>{if(this.watcher===link)this.listeners.forEach(next=>next());};
        this.watcher=link;
        link.on('netAvailable',update);link.on('netLost',update);
        link.register(error=>{if(error&&this.watcher===link)this.watcher=undefined;else update();});
      }catch(_){this.watcher=undefined;}
    }
    return ()=>{
      this.listeners.delete(listener);
      if(!this.listeners.size&&this.watcher){
        const link=this.watcher;this.watcher=undefined;
        try{link.unregister(()=>{});}catch(_){}
      }
    };
  }
}
