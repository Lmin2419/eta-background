// ui/screens/permissions/PermissionHealthScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { abilityAccessCtrl, bundleManager } from '@kit.AbilityKit';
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
