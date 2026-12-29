// HarmonyOS system-owned reminders for PANG. Separate from scheduled model runs.
import { ChatTools,chatToolNames } from '../../foundation/chatTools';
import type { ApproveTool } from '../../foundation/productTools';
import { field,tool } from '../../model';
import { RunControl, ToolResult } from '../../types';
import { parseDateTime,dateLabel } from './schedule';

export interface PersonalReminder {id:number;title:string;when:number;}
export interface PersonalReminderPort {
  list():Promise<PersonalReminder[]>;
  create(when:number,title:string):Promise<number>;
  cancel(id:number):Promise<void>;
}
export type ReminderFailure='title'|'time'|'past'|'disabled'|'rejected'|'service';
export class ReminderError extends Error {
  constructor(readonly reason:ReminderFailure,message:string){super(message);}
}
function titleFor(raw:unknown):string{
  if(typeof raw!=='string'||!raw.trim()||/[\u0000-\u001f\u007f]/.test(raw))throw new ReminderError('title','请填写单行提醒内容');
  return raw.trim();
}
function present(row:PersonalReminder):Record<string,unknown>{return {id:row.id,title:row.title,when:dateLabel(row.when)};}
export class PersonalReminders{
  constructor(private port:PersonalReminderPort,private now:()=>number=Date.now){}
  async list():Promise<PersonalReminder[]>{
    const rows=await this.port.list();
    if(!Array.isArray(rows))throw new ReminderError('service','NOTIFICATION_SERVICE');
    const seen=new Set<number>();
    for(const row of rows){
      if(!row||!Number.isSafeInteger(row.id)||row.id<0||seen.has(row.id)||!Number.isFinite(row.when)||
        typeof row.title!=='string'||!row.title.trim())throw new ReminderError('service','NOTIFICATION_SERVICE');
      seen.add(row.id);
    }
    const now=this.now();
    return rows.filter(r=>r.when>now).sort((a,b)=>a.when-b.when);
  }
  prepare(title:unknown,when:unknown):PersonalReminder{
    let epoch:number;
    try{epoch=parseDateTime(typeof when==='string'?when:'');}
    catch(_){throw new ReminderError('time','请填本地日期和时间');}
    if(epoch<=this.now())throw new ReminderError('past','提醒时间必须在未来');
    return {id:-1,when:epoch,title:titleFor(title)};
  }
  async create(title:string,when:string):Promise<PersonalReminder>{
    const entry=this.prepare(title,when);
    const id=await this.port.create(entry.when,entry.title);
    if(!Number.isSafeInteger(id)||id<0)throw new ReminderError('rejected','系统未接受提醒，请检查权限和提醒数量');
    return {...entry,id};
  }
  async cancel(row:PersonalReminder):Promise<void>{
    const current=(await this.list()).find(r=>r.id===row.id);
    if(!current||current.title!==row.title||current.when!==row.when)throw Error('提醒已过期或发生变化，请刷新');
    await this.port.cancel(row.id);
  }
}
const descriptions=[
  tool('set_reminder','经用户确认后设置一次性系统提醒，使用手机本地时间。',{title:field('string','单行提醒内容'),when:field('string','未来本地时间 YYYY-MM-DD HH:mm')},['title','when']),
  tool('list_reminders','经用户确认后列出 PANG 的待办系统提醒。',{},[]),
  tool('cancel_reminder','经用户确认后撤销 PANG 的一条系统提醒。',{id:field('integer','通过 list_reminders 得到的提醒 ID')},['id'])
];
export function reminderTools(service:PersonalReminders,approve:ApproveTool,visible:()=>boolean,disabled:string[]):ChatTools{
  const definitions=descriptions.filter(d=>!disabled.includes(chatToolNames([d])[0]));
  return {definitions,device:{invalidate(){},async execute(name,args,control:RunControl):Promise<ToolResult>{
    if(!chatToolNames(definitions).includes(name))return {ok:false,code:'UNKNOWN_TOOL'};
    const denied:ToolResult={ok:false,code:'DENIED',message:'未获用户确认'};
    if(!visible())return denied;
    try{
      control.check();
      if(name==='list_reminders'){
        if(!await approve('允许本次对话读取 PANG 的待办提醒内容？',{})||!visible())return denied;
        control.check();const list=await service.list();control.check();
        if(!visible())return denied;
        return {ok:true,data:{reminders:list.map(present)}};
      }
      if(name==='set_reminder'){
        const entry=service.prepare(args.title,args.when),when=dateLabel(entry.when);
        if(!await approve('设置系统提醒',{title:entry.title,when})||!visible())return denied;
        control.check();
        return {ok:true,data:present(await service.create(entry.title,when))};
      }
      const row=(await service.list()).find(r=>r.id===args.id);
      if(!row)return {ok:false,code:'NOT_FOUND',message:'未找到待办提醒'};
      control.check();
      if(!visible()||!await approve('撤销系统提醒',present(row))||!visible())return denied;
      control.check();await service.cancel(row);
      return {ok:true,data:{id:row.id,cancelled:true}};
    }catch(_){
      control.check();
      return {ok:false,code:'REMINDER_FAILED',message:'请检查日期、系统通知权限或待办提醒数量'};
    }
  }}};
}
