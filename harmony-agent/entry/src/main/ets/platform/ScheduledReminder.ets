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
    try{return await this.readCalendar();}
    catch(_){throw new ReminderError('service','NOTIFICATION_SERVICE');}
  }
  private async readCalendar():Promise<PersonalReminder[]>{
    const out:PersonalReminder[]=[];
    for(const entry of await reminderAgentManager.getAllValidReminders()){
      const request=entry.reminderReq;
      if(request.reminderType!==reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR||
        !request.groupId?.startsWith('pang-personal-'))continue;
      const date=(request as reminderAgentManager.ReminderRequestCalendar).dateTime;
      // Date normalizes invalid days or times. Do not silently display a
      // different reminder date when the service returns a malformed record.
      const second=date.second??0;
      const time=new Date(date.year,date.month-1,date.day,date.hour,date.minute,second);
      if(time.getFullYear()!==date.year||time.getMonth()+1!==date.month||time.getDate()!==date.day||
        time.getHours()!==date.hour||time.getMinutes()!==date.minute||time.getSeconds()!==second||
        !Number.isSafeInteger(entry.reminderId)||entry.reminderId<0||!request.content?.trim()){
        throw new ReminderError('service','NOTIFICATION_SERVICE');
      }
      out.push({id:entry.reminderId,title:request.content,when:time.getTime()});
    }
    return out;
  }
  private async submit(when:number,title:string,userAction:boolean,personal:boolean):Promise<number>{
    if(!title?.trim())throw new ReminderError('title','请填写单行提醒内容');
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
    let packageName='',suffix='';
    try{
      packageName=bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT).name;
      suffix=util.generateRandomUUID();
      if(!packageName?.trim()||!suffix?.trim())throw Error('Missing reminder destination');
    }catch(_){throw new ReminderError('service','NOTIFICATION_SERVICE');}
    const req:reminderAgentManager.ReminderRequestCalendar={
      reminderType:reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR,
      dateTime:{year:d.getFullYear(),month:d.getMonth()+1,day:d.getDate(),hour:d.getHours(),minute:d.getMinutes(),second:d.getSeconds()},
      groupId:(personal?'pang-personal-':'pang-schedule-')+suffix,
      title:'PANG',content:title,expiredContent:title,ringDuration:0,tapDismissed:true,
      notificationId:100000000+Math.floor(Math.random()*800000000),
      wantAgent:{pkgName:packageName,abilityName:'EntryAbility'}
    };
    try{
      const id=await reminderAgentManager.publishReminder(req);
      if(!Number.isSafeInteger(id)||id<0)throw Error('invalid reminder');
      return id;
    }catch(_){throw new ReminderError('rejected','系统未接受提醒，请检查权限和提醒数量');}
  }
  async cancel(id:number):Promise<void>{await reminderAgentManager.cancelReminder(id);}
}
