import { reminderAgentManager } from '@kit.BackgroundTasksKit';
import { notificationManager } from '@kit.NotificationKit';
import { bundleManager, common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { PersonalReminder,PersonalReminderPort,ReminderError } from '../core/pang/tasks/personalReminders';
import { notificationAccess,notificationFailure,permissionNotice } from '../core/pang/tasks/taskNotificationAccess';
import { AlarmPort } from '../core/pang/tasks/scheduledTasks';

/** Agent reminders are system-owned. The app never claims they start background inference. */
export class ScheduledReminder implements AlarmPort,PersonalReminderPort{
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  publish(when:number,title:string,userAction:boolean):Promise<number>{
    return this.submit(when,title,userAction,false);
  }
  create(when:number,title:string):Promise<number>{return this.submit(when,title,true,true);}
  async list():Promise<PersonalReminder[]>{
    const out:PersonalReminder[]=[];
    for(const entry of await reminderAgentManager.getAllValidReminders()){
      const request=entry.reminderReq;
      if(request.reminderType!==reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR||
        !request.groupId?.startsWith('pang-personal-'))continue;
      const date=(request as reminderAgentManager.ReminderRequestCalendar).dateTime;
      const epoch=new Date(date.year,date.month-1,date.day,date.hour,date.minute,date.second||0).getTime();
      out.push({id:entry.reminderId,title:request.content||'',when:epoch});
    }
    return out;
  }
  private async submit(when:number,title:string,userAction:boolean,personal:boolean):Promise<number>{
    if(!Number.isFinite(when)||when<=Date.now())throw new ReminderError('past','提醒时间已过，请重新选择');
    let granted=false;
    try{
      granted=await notificationAccess(userAction,()=>notificationManager.isNotificationEnabled(),
        ()=>notificationManager.requestEnableNotification(this.context));
    }catch(error){
      if(notificationFailure(error)!==permissionNotice)throw new ReminderError('service','NOTIFICATION_SERVICE');
    }
    if(!granted)throw new ReminderError('disabled',permissionNotice);
    if(when<=Date.now())throw new ReminderError('past','提醒时间已过，请重新选择');
    const d=new Date(when);
    const req:reminderAgentManager.ReminderRequestCalendar={
      reminderType:reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR,
      dateTime:{year:d.getFullYear(),month:d.getMonth()+1,day:d.getDate(),hour:d.getHours(),minute:d.getMinutes(),second:d.getSeconds()},
      groupId:(personal?'pang-personal-':'pang-schedule-')+util.generateRandomUUID(),
      title:'PANG',content:title,expiredContent:title,ringDuration:0,tapDismissed:true,
      notificationId:100000000+Math.floor(Math.random()*800000000),
      wantAgent:{pkgName:bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).name,abilityName:'EntryAbility'}
    };
    try{
      const id=await reminderAgentManager.publishReminder(req);
      if(!Number.isSafeInteger(id)||id<0)throw Error('invalid reminder');
      return id;
    }catch(_){throw new ReminderError('rejected','系统未接受提醒，请检查权限和提醒数量');}
  }
  async cancel(id:number):Promise<void>{await reminderAgentManager.cancelReminder(id);}
}
