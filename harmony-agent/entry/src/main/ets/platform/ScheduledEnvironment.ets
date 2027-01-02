// Harmony services for ScheduledTaskEvents.kt and ScheduledTaskNotificationManager.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { preferences } from '@kit.ArkData';
import { common, bundleManager, wantAgent } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { openTaskNotificationSettings } from './SettingsPermissions';
import { NOTIFICATION_FLAG_CLOSE,privateNotification } from './PrivateNotification';
import batteryInfo from '@ohos.batteryInfo';
import wifiManager from '@ohos.wifiManager';
import { ConversationRepository } from '../core/conversations';
import { DiagnosticLog } from '../core/diagnostics';
import { ScheduleHost } from '../core/pang/tasks/taskRun';
import { readableNetwork, wifiFailure, WifiUnavailable } from '../core/pang/tasks/wifiSchedule';
import { notificationAccess,notificationEnabled } from '../core/pang/tasks/taskNotificationAccess';
import { ScheduledTask } from '../core/pang/tasks/scheduledTasks';

const PROGRESS_ID=98100001;
export class ScheduledEnvironment implements ScheduleHost{
  chats:ConversationRepository;
  private context:common.UIAbilityContext;
  private diagnostics:DiagnosticLog;
  constructor(context:common.UIAbilityContext,chats:ConversationRepository,diagnostics:DiagnosticLog){
    this.context=context;this.chats=chats;this.diagnostics=diagnostics;
  }
  log(stage:string):void{this.diagnostics.record('app',stage,'');}
  firstVisit():boolean{
    const hints=preferences.getPreferencesSync(this.context,{name:'pang-first-use'});
    if(hints.getSync('schedule',false)===true)return false;
    hints.putSync('schedule',true);
    hints.flush().catch(()=>this.log('scheduled.visit.flush'));return true;
  }
  notificationsEnabled():boolean{return notificationManager.isNotificationEnabledSync();}
  openNotifications():Promise<void>{return openTaskNotificationSettings(this.context);}
  charging():boolean{
    const state=batteryInfo.chargingStatus;
    if(state===batteryInfo.BatteryChargeState.ENABLE||state===batteryInfo.BatteryChargeState.FULL)return true;
    if(state===batteryInfo.BatteryChargeState.DISABLE)return false;
    throw Error('unavailable');
  }
  // API 26 GET_WIFI_INFO is a normal system_grant permission. Never request
  // location or peer MAC access and never store the network being observed.
  async wifi():Promise<string>{
    const active=wifiManager.isWifiActive();
    if(typeof active!=='boolean')throw Error('WIFI_FAILED');
    if(!active)throw Error('WIFI_OFFLINE');
    return (await wifiManager.getLinkedInfo())?.ssid||'';
  }
  listen(connected:(ssid:string)=>void,failed:(reason?:WifiUnavailable)=>void):()=>void{
    let generation=0,active=false;
    const listener=(status:number):void=>{
      const at=++generation;
      if(!active||status!==1)return;
      this.wifi().then((ssid:string)=>{if(active&&at===generation)connected(readableNetwork(ssid));})
        .catch((cause:Error)=>{if(active&&at===generation)failed(wifiFailure(cause));});
    };
    const close=():void=>{
      active=false;
      try{wifiManager.off('wifiConnectionChange',listener);}catch(_){this.log('scheduled.wifi.unsubscribe');}
    };
    // No network read until subscription has succeeded. The system can
    // retain a callback even if registration or its cleanup reports an error.
    try{wifiManager.on('wifiConnectionChange',listener);}
    catch(cause){close();throw cause as Error;}
    active=true;
    return close;
  }
  async permission(userAction:boolean=false):Promise<boolean>{
    return notificationAccess(userAction,()=>notificationManager.isNotificationEnabled(),
      ()=>notificationManager.requestEnableNotification(this.context));
  }
  async dismiss():Promise<void>{await notificationManager.cancel(PROGRESS_ID);}
  async notify(task:ScheduledTask,running:boolean):Promise<void>{
    if(!notificationEnabled(await notificationManager.isNotificationEnabled()))throw Error('disabled');
    const manager=this.context.resourceManager;
    const failed=task.history[0]?.status==='failed';
    const status=running?$r('app.string.scheduled_status_running'):failed?
      $r('app.string.scheduled_notification_failed_fallback'):$r('app.string.pang_schedule_result');
    const id=running?PROGRESS_ID:98100002+Math.floor(Math.random()*99999);
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
    if(!own.name?.trim())throw Error('NOTIFICATION_SERVICE');
    const agent=await wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',uri:'harmonyagent://assistant',parameters:{openSchedules:true}}],
      operationType:wantAgent.OperationType.START_ABILITY,requestCode:id,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
    const text=!running&&!failed&&task.history[0]?.summary?task.history[0].summary:manager.getStringSync(status.id);
    const face=await privateNotification(this.context,$r('app.string.route_scheduled_tasks'),task.name,text);
    if(!agent||!face.title?.trim()||!face.text?.trim())throw Error('NOTIFICATION_SERVICE');
    const card:notificationManager.NotificationRequest={id,
      notificationSlotType:running?notificationManager.SlotType.CONTENT_INFORMATION:notificationManager.SlotType.SERVICE_INFORMATION,
      content:{notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal:{title:face.title,text:face.text}},tapDismissed:!running,isAlertOnce:running,wantAgent:agent};
    if(face.hideOnLock)card.notificationFlags={lockScreenEnabled:NOTIFICATION_FLAG_CLOSE};
    await notificationManager.publish(card);
  }
}
