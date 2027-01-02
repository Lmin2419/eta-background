// Harmony services for ScheduledTaskEvents.kt and ScheduledTaskNotificationManager.kt @ 263f2bc56.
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
  private visited:boolean=false;
  async prepareIntro():Promise<void>{
    const hints=await preferences.getPreferences(this.context,{name:'pang-first-use'});
    const value=await hints.get('schedule',false);
    if(typeof value!=='boolean')throw Error('invalid schedule intro flag');
    this.visited=value;
  }
  private async markSeen():Promise<void>{
    const hints=await preferences.getPreferences(this.context,{name:'pang-first-use'});
    await hints.put('schedule',true);
    await hints.flush();
  }
  firstVisit():boolean{
    if(this.visited)return false;
    this.visited=true;
    this.markSeen().catch(()=>this.log('scheduled.visit.flush'));return true;
  }
  checkNotifications():Promise<boolean>{return notificationManager.isNotificationEnabled();}
  // Synchronous port retained for callers explicitly requesting a snapshot.
  // App entry, foreground changes, save and notification settings use checkNotifications.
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
  private progressIds:Map<string,number>=new Map();
  private progressSequence:number=PROGRESS_ID;
  async dismiss(taskId:string=''):Promise<void>{
    const id=this.progressIds.get(taskId);
    if(id===undefined)return;
    this.progressIds.delete(taskId);
    await notificationManager.cancel(id);
  }
  async notify(task:ScheduledTask,running:boolean):Promise<void>{
    const id=running?this.progressSequence--:98100002+Math.floor(Math.random()*99999);
    if(running)this.progressIds.set(task.id,id);
    if(!notificationEnabled(await notificationManager.isNotificationEnabled()))throw Error('disabled');
    const manager=this.context.resourceManager;
    const failed=task.history[0]?.status==='failed';
    const status=running?$r('app.string.scheduled_status_running'):failed?
      $r('app.string.scheduled_notification_failed_fallback'):$r('app.string.pang_schedule_result');
    const flags=bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT;
    const own=typeof bundleManager.getBundleInfoForSelf==='function'?
      await bundleManager.getBundleInfoForSelf(flags):bundleManager.getBundleInfoForSelfSync(flags);
    if(!own.name?.trim())throw Error('NOTIFICATION_SERVICE');
    const agent=await wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',uri:'harmonyagent://assistant',parameters:{openSchedules:true}}],
      operationType:wantAgent.OperationType.START_ABILITY,requestCode:id,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
    const text=!running&&!failed&&task.history[0]?.summary?task.history[0].summary:
      typeof manager.getStringValue==='function'?await manager.getStringValue(status.id):manager.getStringSync(status.id);
    const face=await privateNotification(this.context,$r('app.string.route_scheduled_tasks'),task.name,text);
    if(!agent||!face.title?.trim()||!face.text?.trim())throw Error('NOTIFICATION_SERVICE');
    const card:notificationManager.NotificationRequest={id,
      notificationSlotType:running?notificationManager.SlotType.CONTENT_INFORMATION:notificationManager.SlotType.SERVICE_INFORMATION,
      content:{notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal:{title:face.title,text:face.text}},tapDismissed:!running,isAlertOnce:running,wantAgent:agent};
    if(face.hideOnLock)card.notificationFlags={lockScreenEnabled:NOTIFICATION_FLAG_CLOSE};
    if(running&&this.progressIds.get(task.id)!==id)return;
    await notificationManager.publish(card);
    // A stop can race with the system publish. Never leave a stale progress
    // card or cancel the notification belonging to the next run of this task.
    if(running&&this.progressIds.get(task.id)!==id)await notificationManager.cancel(id);
  }
}
