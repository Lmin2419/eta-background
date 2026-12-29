// Ported from agent/scheduler/ScheduledTaskEvents.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type WifiUnavailable='denied'|'unsupported'|'disabled'|'failed';
export function wifiFailure(cause:unknown):WifiUnavailable{
  const code=(cause as {code?:number}|undefined)?.code;
  if(code===201)return 'denied';
  if(code===801)return 'unsupported';
  if(code===2501001||cause instanceof Error&&cause.message==='WIFI_OFFLINE')return 'disabled';
  return 'failed';
}
export function wifiNotice(failure:WifiUnavailable):string{
  switch(failure){
    case 'denied':return 'WIFI_DENIED';
    case 'unsupported':return 'WIFI_UNSUPPORTED';
    case 'failed':return 'WIFI_FAILED';
    case 'disabled':return '请打开 Wi-Fi 并连接网络，或手动填写 Wi-Fi 名称';
  }
}
// The OS can return a placeholder without a usable name. Never present that
// placeholder or device identifiers as a trigger, and never log an SSID.
export function networkName(value:string|undefined):string{
  const name=(value??'').trim().replace(/^"(.*)"$/,'$1');
  return !name.trim()||name.toLowerCase()==='<unknown ssid>'?'':name;
}
export function readableNetwork(value:string|undefined):string{
  const name=networkName(value);
  if(!name)throw Error('WIFI_OFFLINE');
  return name;
}
