// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface NetworkAvailability{
  online?():boolean;
  check?(host:string):Promise<boolean>;
  resume?():void;
  observe(listener:()=>void):()=>void;
}
export function requiresNetwork(endpoint:string):boolean{
  const match=/^https?:\/\/(?:[^/?#@]*@)?(\[[^\]]+\]|[^/:?#]+)(?:[:/?#]|$)/i.exec(endpoint);
  const host=(match?.[1]||'').toLowerCase();
  return !!host&&!host.startsWith('127.')&&!['localhost','[::1]','::1','0.0.0.0'].includes(host);
}
export function waitingMarker(turnId:string):string{return 'offline37-'+turnId+'-user';}

/** Recovery looks up only the configured model host. It never makes a
 * second HTTP request, passes credentials, or follows a server override. */
export function waitingHost(endpoint:string):string {
  const found=/^https?:\/\/(\[[a-f\d:.]+\]|[a-z\d.-]+)(?::\d{1,5})?(?:[/?#]|$)/i.exec(endpoint);
  if(!found||!requiresNetwork(endpoint))return '';
  return found[1].toLowerCase().replace(/^\[|\]$/g,'');
}

/** A single lookup is shared by visible waiting messages. Nothing is
 * cached across checks: a previous positive result cannot authorize a send. */
export class WaitingLookup {
  private current=new Map<string,Promise<boolean>>();
  constructor(private resolve:(host:string)=>Promise<boolean>){}
  check(host:string):Promise<boolean>{
    if(!host)return Promise.resolve(false);
    const running=this.current.get(host);
    if(running)return running;
    const result=this.lookup(host);
    this.current.set(host,result);
    void result.then(()=>{this.current.delete(host);});
    return result;
  }
  private async lookup(host:string):Promise<boolean>{
    try{return await this.resolve(host);}catch(_){return false;}
  }
}
