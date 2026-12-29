// Adapted from ui/notifications/PrivateNotification.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { deviceInfo,screenLock } from '@kit.BasicServicesKit';
import { NotificationFace,notificationFace } from '../core/notices/privateNotification';

// API 23 notificationFlags uses NotificationFlagStatus.TYPE_CLOSE. The enum itself
// is absent from the public SDK's NotificationKit exports.
export const NOTIFICATION_FLAG_CLOSE=2;

export async function privateNotification(context:common.UIAbilityContext,publicTitle:Resource,privateTitle:string,
  privateText:string,allowDetails:boolean=false):Promise<NotificationFace>{
  let locked=true;
  if(!allowDetails&&deviceInfo.sdkApiVersion>=23){
    try{locked=await screenLock.isScreenLocked();}catch(_){locked=true;}
  }
  const manager=context.resourceManager;
  return notificationFace(deviceInfo.sdkApiVersion,locked,allowDetails,manager.getStringSync(publicTitle.id),
    manager.getStringSync($r('app.string.hig_unlock_to_view').id),privateTitle,privateText);
}
