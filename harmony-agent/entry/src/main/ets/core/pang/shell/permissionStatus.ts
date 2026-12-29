// Ported from ui/screens/permissions/PermissionHealthScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type PermissionState='allowed'|'denied'|'unknown';
// Device methods are injected only into the system permission boundary.
export interface SettingsAccessPort {
  notifications():boolean;
  microphone():number;
  requestMicrophone():Promise<number[]>;
  openMicrophone():Promise<number[]>;
  openNotifications():Promise<void>;
}
export interface PermissionSummary {
  notifications:PermissionState;
  microphone:PermissionState;
  missing:number;
}
export function microphoneState(grant:unknown):PermissionState{
  // @ohos.abilityAccessCtrl GrantStatus. In particular, null is not 0.
  return grant===0?'allowed':grant===-1?'denied':'unknown';
}
export function permissionStatus(notifications:()=>boolean,microphone:()=>number):PermissionSummary{
  let notice:PermissionState='unknown',mic:PermissionState='unknown';
  try{
    const value=notifications();
    if(typeof value==='boolean')notice=value?'allowed':'denied';
  }catch(_){/* Keep the other status readable. */}
  try{mic=microphoneState(microphone());}catch(_){/* Read only. Never request on a failed status check. */}
  const missing=notice==='unknown'||mic==='unknown'?-1:Number(notice==='denied')+Number(mic==='denied');
  return {notifications:notice,microphone:mic,missing};
}
export async function microphoneAction(retry:boolean,request:()=>Promise<number[]>,openSystem:()=>Promise<number[]>):Promise<PermissionState>{
  // Only a second explicit tap after a refusal may open the settings dialog.
  // An SDK error or empty result is not a decision from the user.
  const values=await (retry?openSystem():request());
  return Array.isArray(values)&&values.length===1?microphoneState(values[0]):'unknown';
}
