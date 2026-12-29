// Ported from ui/app/WaitingForNetwork37.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface NetworkAvailability{
  online():boolean;
  observe(listener:()=>void):()=>void;
}
export function requiresNetwork(endpoint:string):boolean{
  const match=/^https?:\/\/(?:[^/?#@]*@)?(\[[^\]]+\]|[^/:?#]+)(?:[:/?#]|$)/i.exec(endpoint);
  const host=(match?.[1]||'').toLowerCase();
  return !!host&&!host.startsWith('127.')&&!['localhost','[::1]','::1','0.0.0.0'].includes(host);
}
export function waitingMarker(turnId:string):string{return 'offline37-'+turnId+'-user';}
