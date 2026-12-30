// ui/screens/permissions/PermissionHealthScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { permissionStatus,SettingsAccessPort } from '../core/pang/shell/permissionStatus';
import { window } from '@kit.ArkUI';
import { deviceInfo } from '@kit.BasicServicesKit';
import { common, abilityAccessCtrl, bundleManager } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';

export class SettingsPermissions {
  notificationKnown:boolean=false;
  microphoneKnown:boolean=false;
  notifications:boolean=false;
  microphone:boolean=false;
  missing:number=-1;
}

// Read-only. A prompt is reserved for an explicit action on the permission page.
export function readSettingsPermissions(access?:SettingsAccessPort):SettingsPermissions{
  const result=new SettingsPermissions();
  const status=permissionStatus(()=>access?access.notifications():notificationManager.isNotificationEnabledSync(),()=>{
    if(access)return access.microphone();
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    if(!Number.isSafeInteger(own.appInfo.accessTokenId)||own.appInfo.accessTokenId<=0)throw Error('missing application information');
    const atm=abilityAccessCtrl.createAtManager();
    return atm.checkAccessTokenSync(own.appInfo.accessTokenId,'ohos.permission.MICROPHONE');
  });
  result.notificationKnown=status.notifications!=='unknown';
  result.microphoneKnown=status.microphone!=='unknown';
  result.notifications=status.notifications==='allowed';
  result.microphone=status.microphone==='allowed';
  result.missing=status.missing;
  return result;
}


// SettingsWithResult is API 26. On older supported devices the system settings
// call returns before the user has changed a switch, so re-read on window focus.
export async function openTaskNotificationSettings(context:common.UIAbilityContext):Promise<void>{
  if(deviceInfo.sdkApiVersion>=26)await notificationManager.openNotificationSettingsWithResult(context);
  else await notificationManager.openNotificationSettings(context);
}

export function watchSettingsReturn(context:common.UIAbilityContext,read:()=>void):()=>void{
  let listening=true;
  let source:window.Window|undefined=undefined;
  const focus=(event:window.WindowEventType):void=>{
    if(listening&&event===window.WindowEventType.WINDOW_ACTIVE)read();
  };
  try{
    window.getLastWindow(context).then((current:window.Window)=>{
      if(!listening)return;
      current.on('windowEvent',focus);source=current;
    }).catch(()=>{});
  }catch(_){/* Unavailable in Previewer. The initial status read is independent. */}
  return ()=>{
    listening=false;
    try{source?.off('windowEvent',focus);}catch(_){/* Window is already gone. */}
  };
}

// Invoked by the microphone row only. An empty or unrelated reply is not a refusal.
export async function requestMicrophoneAccess(context:common.UIAbilityContext):Promise<boolean>{
  const result=await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(context,['ohos.permission.MICROPHONE']);
  if(result.permissions.length!==1||result.permissions[0]!=='ohos.permission.MICROPHONE'||result.authResults.length!==1){
    throw Error('Missing microphone result');
  }
  if(result.authResults[0]===abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED)return true;
  if(result.authResults[0]===abilityAccessCtrl.GrantStatus.PERMISSION_DENIED)return false;
  throw Error('Unexpected microphone result');
}
