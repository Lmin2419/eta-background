// ui/screens/permissions/PermissionHealthScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { window } from '@kit.ArkUI';
import { deviceInfo } from '@kit.BasicServicesKit';
import { common, abilityAccessCtrl, bundleManager } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';

export class SettingsPermissions {
  notifications:boolean=false;
  microphone:boolean=false;
  missing:number=-1;
}

// Read-only. A prompt is reserved for an explicit action on the permission page.
export function readSettingsPermissions():SettingsPermissions{
  const result=new SettingsPermissions();
  let unknown=false;
  try{
    result.notifications=notificationManager.isNotificationEnabledSync()===true;
  }catch(_){unknown=true;}
  try{
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    const atm=abilityAccessCtrl.createAtManager();
    result.microphone=atm.checkAccessTokenSync(own.appInfo.accessTokenId,'ohos.permission.MICROPHONE')===
      abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED;
  }catch(_){unknown=true;}
  if(!unknown)result.missing=(result.notifications?0:1)+(result.microphone?0:1);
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
