// ui/screens/permissions/PermissionHealthScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { abilityAccessCtrl, bundleManager, common } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';

export class SettingsPermissions {
  notifications:boolean=false;
  microphone:boolean=false;
  notificationsKnown:boolean=false;
  microphoneKnown:boolean=false;
  missing:number=-1;
}

// Read-only. A prompt is reserved for an explicit action on the permission page.
export function readSettingsPermissions():SettingsPermissions{
  const result=new SettingsPermissions();
  try{
    const enabled=notificationManager.isNotificationEnabledSync();
    if(typeof enabled==='boolean'){
      result.notifications=enabled;
      result.notificationsKnown=true;
    }
  }catch(_){result.notificationsKnown=false;}
  try{
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    const id=own.appInfo.accessTokenId;
    if(Number.isInteger(id)&&id>0){
      const grant=abilityAccessCtrl.createAtManager().checkAccessTokenSync(id,'ohos.permission.MICROPHONE');
      result.microphone=grant===abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED;
      result.microphoneKnown=result.microphone||grant===abilityAccessCtrl.GrantStatus.PERMISSION_DENIED;
    }
  }catch(_){result.microphoneKnown=false;}
  if(result.notificationsKnown&&result.microphoneKnown){
    result.missing=(result.notifications?0:1)+(result.microphone?0:1);
  }
  return result;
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
