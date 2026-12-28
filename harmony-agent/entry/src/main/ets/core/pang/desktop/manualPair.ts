// DesktopBridgeSettingsScreen.kt @ bc970716, adapted to the pinned Harmony TLS transport.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {desktopPair} from './desktopSocket';

export type ManualPairResult={code:string;error:''|'address'|'pin'|'token'};
/** A hand-entered host, pin and token must describe the same endpoint as a
 * scanned code. Never infer a pin from a connection or reuse a previous token. */
export function manualPair(address:string,pin:string,token:string):ManualPairResult{
  const host=/^https:\/\/([a-z0-9.-]+(?::[0-9]{1,5})?)\/?$/i.exec(address.trim())?.[1];
  if(!host)return {code:'',error:'address'};
  pin=pin.trim();
  token=token.trim();
  if(!/^[A-Za-z0-9_-]{43}$/.test(pin))return {code:'',error:'pin'};
  if(!/^[a-z0-9._~+\/-]+=*$/i.test(token))return {code:'',error:'token'};
  const code='pxp://'+host+'?pin='+pin+'&token='+encodeURIComponent(token);
  return desktopPair(code)?{code,error:''}:{code:'',error:'address'};
}
