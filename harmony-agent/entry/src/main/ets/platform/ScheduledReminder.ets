import { reminderAgentManager } from '@kit.BackgroundTasksKit';
import { notificationManager } from '@kit.NotificationKit';
import { bundleManager, common } from '@kit.AbilityKit';
import { AlarmPort } from '../core/pang/tasks/scheduledTasks';

/** Agent reminders are system-owned. The app never claims they start background inference. */
export class ScheduledReminder implements AlarmPort{
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  async publish(when:number,title:string,userAction:boolean):Promise<number>{
    try{
      if(userAction&&!await notificationManager.isNotificationEnabled())await notificationManager.requestEnableNotification(this.context);
      if(!await notificationManager.isNotificationEnabled())throw Error('disabled');
    }catch(_){throw Error('请先在系统设置中允许 PANG 发送通知');}
    if(when<=Date.now())throw Error('提醒时间已过，请重新选择');
    const d=new Date(when);
    const req:reminderAgentManager.ReminderRequestCalendar={
      reminderType:reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR,
      dateTime:{year:d.getFullYear(),month:d.getMonth()+1,day:d.getDate(),hour:d.getHours(),minute:d.getMinutes(),second:d.getSeconds()},
      title:'PANG',content:title,expiredContent:title,ringDuration:0,tapDismissed:true,
      notificationId:100000000+Math.floor(Math.random()*800000000),
      wantAgent:{pkgName:bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).name,abilityName:'EntryAbility'}
    };
    try{return await reminderAgentManager.publishReminder(req);}
    catch(_){throw Error('系统未接受提醒，请检查权限和提醒数量');}
  }
  async cancel(id:number):Promise<void>{await reminderAgentManager.cancelReminder(id);}
}
