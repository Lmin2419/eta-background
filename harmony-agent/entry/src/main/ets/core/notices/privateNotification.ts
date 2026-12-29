// Adapted from ui/notifications/PrivateNotification.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface NotificationFace {title:string;text:string;redacted:boolean;hideOnLock:boolean;}

// NotificationFlags.lockScreenEnabled can only be closed (API 23+). It cannot provide
// two versions of the same notification. Before API 23 always use the public face,
// even while unlocked, because an already posted notification survives a later lock.
export function notificationFace(api:number,locked:boolean,allowDetails:boolean,publicTitle:string,
  unlockHint:string,privateTitle:string,privateText:string):NotificationFace{
  if(allowDetails!==true&&(locked!==false||!(api>=23))){
    return {title:publicTitle,text:unlockHint,redacted:true,hideOnLock:false};
  }
  return {title:privateTitle||publicTitle,text:privateText,redacted:false,hideOnLock:allowDetails!==true};
}

// Match AgentExecutionService.scheduleCompletionAlert. The original card is still
// posted, even if the system disallows banners or the result is visible in-app.
export function shouldRequestBanner(enabled:boolean,elapsed:number,active:boolean,interactive:boolean):boolean{
  return enabled&&elapsed>=0&&elapsed<=2000&&active&&interactive;
}
