// Ported from DesktopLinkSettings.kt and DesktopBridge notifications @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common, bundleManager, wantAgent } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { DiagnosticLog } from '../core/diagnostics';
import { DesktopNoticeKind, DesktopNoticePort } from '../core/pang/desktop/desktopReminders';
import { DatabaseDocumentStorage } from './RuntimeStorage';

export class DesktopNotices implements DesktopNoticePort {
  private context:common.UIAbilityContext;
  private store:DatabaseDocumentStorage;
  private logbook:DiagnosticLog;
  constructor(context:common.UIAbilityContext,store:DatabaseDocumentStorage,logbook:DiagnosticLog){
    this.context=context;this.store=store;this.logbook=logbook;
  }
  read():Promise<string>{return this.store.read();}
  write(raw:string):Promise<void>{return this.store.write(raw);}
  log(stage:string):void{this.logbook.record('app',stage,'');}
  private async status():Promise<boolean>{
    const enabled=await notificationManager.isNotificationEnabled();
    if(typeof enabled!=='boolean')throw Error('notification service unavailable');
    return enabled;
  }
  async request():Promise<boolean>{
    if(await this.status())return true;
    await notificationManager.requestEnableNotification(this.context);
    return this.status();
  }
  async connection(online:boolean,quiet:boolean,refresh:boolean):Promise<void>{
    const id=98299999;
    if(!online){await notificationManager.cancel(id);return;}
    if(!await this.status())return;
    if(refresh){
      // A dismissed card no longer needs a tap destination. Do not recreate it.
      const active=await notificationManager.getActiveNotifications();
      if(!Array.isArray(active))throw Error('notification service unavailable');
      if(!active.some(row=>row?.id===id))return;
    }
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
    if(!own.name?.trim())throw Error('notification destination unavailable');
    const agent=await wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',
      uri:'harmonyagent://assistant',parameters:{openDesktopSessions:true}}],
      operationType:wantAgent.OperationType.START_ABILITY,requestCode:id,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
    // Harmony does not support isOngoing. Expire stale connections even when
    // the process is suspended, and respect a dismissed notification.
    const message=this.context.resourceManager.getStringSync($r('app.string.desktop_link_connected').id);
    if(!agent||!message?.trim())throw Error('notification content unavailable');
    await notificationManager.publish({id,notificationSlotType:quiet?notificationManager.SlotType.CONTENT_INFORMATION:
      notificationManager.SlotType.SERVICE_INFORMATION,isAlertOnce:true,updateOnly:refresh,
      autoDeletedTime:Date.now()+90000,tapDismissed:false,wantAgent:agent,
      content:{notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal:{title:'PANG',text:message}}});
  }
  async show(kind:DesktopNoticeKind,sessionId:string,sound:boolean):Promise<void>{
    if(!sessionId?.trim())throw Error('notification destination unavailable');
    if(!await this.status())throw Error('disabled');
    const manager=this.context.resourceManager;
    const label=kind==='approval'?$r('app.string.desktop_link_remind_approval'):kind==='question'?
      $r('app.string.desktop_link_remind_question'):kind==='error'?$r('app.string.desktop_link_remind_error'):
        $r('app.string.desktop_remind_done_empty');
    // Keep prompts, answers, model names, session titles and paths off the
    // lock screen. Only the typed navigation request reaches EntryAbility.
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
    const id=98300000+Math.floor(Math.random()*99999);
    if(!own.name?.trim())throw Error('notification destination unavailable');
    const agent=await wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',
      uri:'harmonyagent://assistant',parameters:{openDesktopSession:sessionId}}],
      operationType:wantAgent.OperationType.START_ABILITY,requestCode:id,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
    const message=manager.getStringSync(label.id);
    if(!agent||!message?.trim())throw Error('notification content unavailable');
    await notificationManager.publish({id,notificationSlotType:sound?notificationManager.SlotType.SERVICE_INFORMATION:
      notificationManager.SlotType.CONTENT_INFORMATION,tapDismissed:true,wantAgent:agent,
      content:{notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal:{title:'PANG',text:message}}});
  }
}
