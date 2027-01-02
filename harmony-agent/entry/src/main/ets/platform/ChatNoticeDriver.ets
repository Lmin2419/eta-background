import { common, bundleManager, wantAgent, WantAgent } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { privateNotification,NOTIFICATION_FLAG_CLOSE } from './PrivateNotification';
import { deviceInfo,screenLock,power } from '@kit.BasicServicesKit';
import { systemDateTime } from '@kit.BasicServicesKit';
import { notificationAccess,notificationEnabled,notificationFailure,permissionNotice } from '../core/pang/tasks/taskNotificationAccess';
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
  async enabled():Promise<boolean>{
    return notificationEnabled(await notificationManager.isNotificationEnabled());
  }
  async request():Promise<boolean>{
    try{
      return await notificationAccess(true,()=>this.enabled(),()=>notificationManager.requestEnableNotification(this.context()));
    }catch(error){
      if(notificationFailure(error)===permissionNotice)return false;
      throw Error('NOTIFICATION_SERVICE');
    }
  }
  async activeIds():Promise<number[]>{
    const cards=await notificationManager.getActiveNotifications();
    if(!Array.isArray(cards))throw Error('NOTIFICATION_SERVICE');
    const ids:number[]=[];
    for(const card of cards){
      // A broken snapshot is not evidence that the user dismissed a card.
      if(!card||typeof card.id!=='number'||!Number.isInteger(card.id))throw Error('NOTIFICATION_SERVICE');
      ids.push(card.id);
    }
    return ids;
  }
  async canAlert():Promise<boolean>{
    try{return this.screenOn&&power.isActive()===true&&(await screenLock.isScreenLocked())===false;}
    catch(_){return false;}
  }
  private async agent(view:NoticeView,action:string,offset:number):Promise<WantAgent>{
    const own=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    if(!own?.name?.trim())throw Error('NOTIFICATION_SERVICE');
    const target=await wantAgent.getWantAgent({wants:[{bundleName:own.name,abilityName:'EntryAbility',uri:'harmonyagent://assistant',parameters:{runId:view.runId,conversationId:view.conversationId,taskAction:action,taskToken:view.token}}],operationType:wantAgent.OperationType.START_ABILITY,requestCode:view.id*8+offset,wantAgentFlags:[wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG]});
    if(!target)throw Error('NOTIFICATION_SERVICE');
    return target;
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
    if(!await this.enabled())throw Error('disabled');
    const started=systemDateTime.getUptime(systemDateTime.TimeType.STARTUP);
    const allowed=view.showOnLockScreen===true;
    const title=allowed?this.conversationTitle(view.conversationId).trim()||view.title:view.title;
    const face=await privateNotification(this.context(),view.terminal?$r('app.string.task_public_done'):
      $r('app.string.task_public_running'),title,this.phase(view.text),allowed);
    if(!face.title?.trim()||!face.text?.trim())throw Error('NOTIFICATION_SERVICE');
    const actions:notificationManager.NotificationActionButton[]=[];
    for(let i=0;!face.redacted&&i<view.actions.length;i++){
      const action:NoticeAction=view.actions[i];
      const label=this.context().resourceManager.getStringSync((view.terminal?$r('app.string.task_notice_view'):$r('app.string.action_stop')).id);
      if(!label?.trim())throw Error('NOTIFICATION_SERVICE');
      const button:notificationManager.NotificationActionButton={title:label,wantAgent:await this.agent(view,action.name,i+1)};
      if(action.input)button.userInput={inputKey:'harmony.reply'};
      actions.push(button);
    }
    const open=await this.agent(view,'open',0);
    const content:notificationManager.NotificationContent={
      notificationContentType:notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
      normal:{title:face.title,text:face.text}};
    const card:notificationManager.NotificationRequest={id:view.id,notificationSlotType:notificationManager.SlotType.CONTENT_INFORMATION,
      content,updateOnly:view.updateOnly,tapDismissed:false,isAlertOnce:true,wantAgent:open,actionButtons:actions};
    if(deviceInfo.sdkApiVersion>=23){
      card.notificationFlags={bannerEnabled:NOTIFICATION_FLAG_CLOSE};
      if(face.hideOnLock)card.notificationFlags.lockScreenEnabled=NOTIFICATION_FLAG_CLOSE;
    }
    await notificationManager.publish(card);
    if(!view.alert||!view.terminal||!this.mayAlert(view.conversationId))return;
    await new Promise<void>((resolve)=>{setTimeout(()=>resolve(),120);});
    const active=(await this.activeIds()).includes(view.id);
    const interactive=await this.canAlert();
    const elapsed=systemDateTime.getUptime(systemDateTime.TimeType.STARTUP)-started;
    if(!shouldRequestBanner(this.mayAlert(view.conversationId),elapsed,active,interactive))return;
    // Start a new request. An absent banner flag means use the slot's default.
    const banner:notificationManager.NotificationRequest={id:view.id,
      notificationSlotType:notificationManager.SlotType.SERVICE_INFORMATION,content,
      updateOnly:true,tapDismissed:false,isAlertOnce:false,wantAgent:open,actionButtons:actions};
    if(face.hideOnLock)banner.notificationFlags={lockScreenEnabled:NOTIFICATION_FLAG_CLOSE};
    await notificationManager.publish(banner);
  }
  cancel(id:number):Promise<void>{return notificationManager.cancel(id);}
}
