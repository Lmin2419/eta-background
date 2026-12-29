import { common, bundleManager, wantAgent, WantAgent } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { privateNotification,NOTIFICATION_FLAG_CLOSE } from './PrivateNotification';
import { deviceInfo,screenLock,power } from '@kit.BasicServicesKit';
import { systemDateTime } from '@kit.BasicServicesKit';
import { shouldRequestBanner } from '../core/notices/privateNotification';
import { NotificationDriver, NoticeView, NoticeAction } from '../core/notifications';

export class ChatNoticeDriver implements NotificationDriver {
  screenOn=true;
  private context:()=>common.UIAbilityContext;
  private conversationTitle:(id:string)=>string;
  private mayAlert:(id:string)=>boolean;
  constructor(context:()=>common.UIAbilityContext,title:(id:string)=>string,mayAlert:(id:string)=>boolean){
    this.mayAlert=mayAlert;
    this.context=context;this.conversationTitle=title;
  }
  enabled():Promise<boolean>{return notificationManager.isNotificationEnabled();}
  async request():Promise<boolean>{if(!await this.enabled())await notificationManager.requestEnableNotification(this.context());return this.enabled();}
  async activeIds():Promise<number[]>{return (await notificationManager.getActiveNotifications()).map((n:notificationManager.NotificationRequest):number=>n.id||0);}
  async canAlert():Promise<boolean>{try{return this.screenOn&&power.isActive()&&!await screenLock.isScreenLocked();}catch(_){return false;}}
  private async agent(view:NoticeView,action:string,offset:number):Promise<WantAgent>{
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    return wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',uri:'harmonyagent://assistant',parameters:{runId:view.runId,conversationId:view.conversationId,taskAction:action,taskToken:view.token}}],operationType:wantAgent.OperationType.START_ABILITY,requestCode:view.id*8+offset,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
  }
  private phase(phase:string):string{
    let key:Resource=$r('app.string.pang_local_notice_replying');
    switch(phase){
      case 'preparing': key=$r('app.string.pang_local_notice_preparing');break;
      case 'organizing': key=$r('app.string.pang_local_notice_organizing');break;
      case 'stopping': key=$r('app.string.pang_local_notice_stopping');break;
      case 'completed': key=$r('app.string.task_notice_success');break;
      case 'cancelled': key=$r('app.string.system_notice_stopped');break;
      case 'interrupted':
      case 'failed': key=$r('app.string.task_notice_failed');break;
    }
    return this.context().resourceManager.getStringSync(key.id);
  }
  async publish(view:NoticeView):Promise<void>{
    const started=systemDateTime.getUptime(systemDateTime.TimeType.STARTUP);
    const allowed=view.showOnLockScreen===true;
    const title=allowed?this.conversationTitle(view.conversationId).trim()||view.title:view.title;
    const face=await privateNotification(this.context(),view.terminal?$r('app.string.task_public_done'):
      $r('app.string.task_public_running'),title,this.phase(view.text),allowed);
    const actions:notificationManager.NotificationActionButton[]=[];
    for(let i=0;!face.redacted&&i<view.actions.length;i++){
      const action:NoticeAction=view.actions[i];
      const button:notificationManager.NotificationActionButton={title:this.context().resourceManager.getStringSync((view.terminal?$r('app.string.task_notice_view'):$r('app.string.action_stop')).id),wantAgent:await this.agent(view,action.name,i+1)};
      if(action.input)button.userInput={inputKey:'harmony.reply'};
      actions.push(button);
    }
    const card:notificationManager.NotificationRequest={id:view.id,notificationSlotType:notificationManager.SlotType.CONTENT_INFORMATION,
      notificationFlags:deviceInfo.sdkApiVersion<23?undefined:{bannerEnabled:NOTIFICATION_FLAG_CLOSE,
        lockScreenEnabled:face.hideOnLock?NOTIFICATION_FLAG_CLOSE:undefined},
      content:{notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,normal:{title:face.title,text:face.text}},
      updateOnly:view.updateOnly,tapDismissed:false,isAlertOnce:true,
      wantAgent:await this.agent(view,'open',0),actionButtons:actions};
    await notificationManager.publish(card);
    if(!view.alert||!view.terminal||!this.mayAlert(view.conversationId))return;
    await new Promise<void>((resolve)=>{setTimeout(()=>resolve(),120);});
    const active=(await this.activeIds()).includes(view.id);
    const interactive=await this.canAlert();
    const elapsed=systemDateTime.getUptime(systemDateTime.TimeType.STARTUP)-started;
    if(!shouldRequestBanner(this.mayAlert(view.conversationId),elapsed,active,interactive))return;
    card.notificationSlotType=notificationManager.SlotType.SERVICE_INFORMATION;
    card.notificationFlags=face.hideOnLock?{lockScreenEnabled:NOTIFICATION_FLAG_CLOSE}:undefined;
    card.updateOnly=true;card.isAlertOnce=false;
    await notificationManager.publish(card);
  }
  cancel(id:number):Promise<void>{return notificationManager.cancel(id);}
}
