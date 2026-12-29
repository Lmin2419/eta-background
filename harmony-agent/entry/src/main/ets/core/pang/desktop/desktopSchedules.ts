// Android reference: DesktopScheduleDraft.kt, DesktopSchedulesScreen.kt, DesktopDesk.kt @ bc97071
import {DeskFrame,list,object,str,num} from './desktopControls';
export interface DeskSchedule {
  id:string;title:string;prompt:string;status:string;running:boolean;updatedAt:string;scheduledAt:string;last:string;
  kind:string;time:string;timeZone:string;weekdays:number[];every:number;expression:string;target:string;sessionId:string;cwd:string;
}
export interface DeskDelivery {id:string;sessionId:string;prompt:string;when:string}
export interface DeskHistory {items:DeskDelivery[];pruned:boolean;next:string}
export interface DeskDraft {
  title:string;prompt:string;kind:string;time:string;weekdays:number[];date:string;
  interval:string;unit:number;cron:string;target:string;sessionId:string;cwd:string;
}
export interface DraftCheck {problem:string;fields:DeskFrame}
export function readSchedule(item:DeskFrame):DeskSchedule{
  const rule=object(item.rule),target=object(item.target);
  // DesktopScheduleRule.clock: the plugin may include seconds and fractions.
  // The title-only edit path omits timing and leaves the server value intact.
  const clock=str(rule.time);
  return {id:str(item.id),title:str(item.title),prompt:str(item.prompt),status:str(item.status)||'active',
    running:item.running===true,updatedAt:str(item.updatedAt),scheduledAt:str(item.scheduledAt),
    kind:str(item.kind),time:clock.length>=5?clock.slice(0,5):'',timeZone:str(rule.timeZone),weekdays:Array.isArray(rule.weekdays)?rule.weekdays.map(num):[],
    every:num(rule.everySeconds),expression:str(rule.expression)||str(rule.rrule),target:str(target.kind)||'new_once',
    sessionId:str(target.sessionId),cwd:str(target.cwd),last:str(object(item.lastDelivery).deliveredAt)};
}
export function readHistory(frame:DeskFrame):DeskHistory{
  return {items:list(frame.records).map(r=>({id:str(r.messageId),sessionId:str(r.targetSessionId),
    prompt:str(r.prompt),when:str(r.deliveredAt)||str(r.scheduledAt)})).filter(r=>!!r.sessionId),
    pruned:frame.pruned===true,next:str(frame.nextBefore)};
}
// EtaWeekdayPicker uses one glyph in the button and the whole weekday for
// accessibility. The summary follows DesktopScheduleText.weekdays instead.
export function weekdayName(day:number,locale?:string,style:'narrow'|'long'|'short'='short'):string{
  return new Intl.DateTimeFormat(locale,{weekday:style}).format(new Date(2024,0,day));
}

// DesktopSessionsScreen counts every active item, including ones without a
// next delivery. A missing or malformed date is not a time to show the user.
export interface ScheduleEntry {active:number;next:string}
export function scheduleEntry(items:DeskSchedule[]):ScheduleEntry{
  let active=0,next='',earliest=Number.POSITIVE_INFINITY;
  for(const item of items){
    if(item.status!=='active')continue;
    active++;
    const at=Date.parse(item.scheduledAt);
    if(at<earliest){earliest=at;next=item.scheduledAt;}
  }
  return {active,next};
}

// DesktopScheduleText.ordered. The screen provides the active/paused/ended
// section order. Do not rearrange the plugin snapshot or drop untimed rows.
export function scheduleSection(items:DeskSchedule[],status:string):DeskSchedule[]{
  return items.filter(i=>i.status===status).sort((left,right)=>{
    const a=left.scheduledAt||'~',b=right.scheduledAt||'~';
    if(a!==b)return a<b?-1:1;
    return left.title===right.title?0:left.title<right.title?-1:1;
  });
}

export interface ScheduleMoment {offset:number;text:string}
export function scheduleMoment(stamp:string,locale:string,now=Date.now(),pattern?:string):ScheduleMoment|null{
  const at=new Date(stamp),today=new Date(now);
  if(!Number.isFinite(at.getTime()))return null;
  // Compare civil dates, not elapsed milliseconds. A day can cross a clock change.
  const offset=(Date.UTC(at.getFullYear(),at.getMonth(),at.getDate())-
    Date.UTC(today.getFullYear(),today.getMonth(),today.getDate()))/86400000;
  const clock=pad(at.getHours())+':'+pad(at.getMinutes());
  if(Math.abs(offset)<=1)return {offset,text:clock};
  // The Android bundles use M月d日 HH:mm and MMM d, HH:mm. Format the
  // calendar fields individually so the device locale cannot reorder them.
  if(pattern?.includes('HH:mm')){
    const text=pattern.replace(/MMM|M|d|HH|mm/g,part=>{
      switch(part){
        case 'MMM':return new Intl.DateTimeFormat(locale,{month:'short'}).format(at);
        case 'M':return String(at.getMonth()+1);
        case 'd':return String(at.getDate());
        case 'HH':return pad(at.getHours());
        default:return pad(at.getMinutes());
      }
    });
    return {offset,text};
  }
  const date=new Intl.DateTimeFormat(locale,{month:'short',day:'numeric'}).format(at);
  return {offset,text:date+(locale.startsWith('en')?', ':' ')+clock};
}
// DesktopScheduleText.rule @ bc970716. Presentation must not rewrite the stored timing.
export function scheduleInterval(seconds:number):{count:number;unit:number}{
  const unit=seconds>0&&seconds%86400===0?86400:seconds>0&&seconds%3600===0?3600:60;
  return {count:Math.max(1,Math.floor(seconds/unit)),unit};
}
export function scheduleWeek(weekdays:number[]):{kind:string;days:number[]}{
  const days=Array.from(new Set(weekdays.filter(day=>Number.isInteger(day)&&day>=1&&day<=7))).sort();
  const kind=days.length===7?'daily':days.length===5&&days[4]===5?'workdays':'weekly';
  return {kind,days};
}
export function scheduleZoneSuffix(item:DeskSchedule,localZone=Intl.DateTimeFormat().resolvedOptions().timeZone):string{
  return item.timeZone&&item.timeZone!==localZone&&['daily','weekly','cron'].includes(item.kind)?' ('+item.timeZone+')':'';
}
function pad(n:number):string{return String(n).padStart(2,'0');}
function localDay(date:Date):string{return date.getFullYear()+'-'+pad(date.getMonth()+1)+'-'+pad(date.getDate());}
export function desktopClock(value:string):string{
  const parts=/^(\d{1,2}):?(\d{2})$/.exec(value.trim().replace('：',':'));
  return !parts||Number(parts[1])>23||Number(parts[2])>59?'':pad(Number(parts[1]))+':'+parts[2];
}
export function scheduleDraft(item?:DeskSchedule,reminders=false,now=Date.now()):DeskDraft{
  const tomorrow=new Date(now);tomorrow.setDate(tomorrow.getDate()+1);
  const draft:DeskDraft={title:item?.title||'',prompt:item?.prompt||'',kind:'daily',time:item?.time||'09:00',
    weekdays:[1,2,3,4,5],date:localDay(tomorrow),interval:'1',unit:3600,cron:'0 9 * * 1-5',
    target:reminders?'session':item?.target||'new_once',sessionId:item?.sessionId||'',cwd:item?.cwd||''};
  if(!item)return draft;
  draft.kind=['daily','weekly','every','at','cron'].includes(item.kind)?item.kind:'keep';
  if(item.kind==='weekly')draft.weekdays=item.weekdays.slice();
  if(item.kind==='every'){
    const interval=scheduleInterval(item.every);
    draft.unit=interval.unit;
    draft.interval=String(interval.count);
  }
  if(item.kind==='cron')draft.cron=item.expression;
  if(item.kind==='at'){
    const when=new Date(item.scheduledAt);
    if(!Number.isFinite(when.getTime()))draft.kind='keep';
    else{draft.date=localDay(when);draft.time=pad(when.getHours())+':'+pad(when.getMinutes());}
  }
  return draft;
}
function timingKey(draft:DeskDraft):string{
  return JSON.stringify([draft.kind,draft.time,draft.date,draft.weekdays,draft.interval,draft.unit,draft.cron]);
}
export function checkDraft(draft:DeskDraft,item?:DeskSchedule,reminders=false,
  timeZone=Intl.DateTimeFormat().resolvedOptions().timeZone,now=Date.now()):DraftCheck{
  const bad=(problem:string):DraftCheck=>({problem,fields:{}});
  const title=draft.title.trim(),prompt=draft.prompt.trim(),kind=draft.kind;
  if(!title)return bad('title');
  if(!prompt)return bad('prompt');
  if((reminders||draft.target==='session')&&!draft.sessionId.trim())return bad('session');
  const original=scheduleDraft(item,reminders,now),fields:DeskFrame={};
  if(title!==item?.title)fields.title=title;
  if(prompt!==item?.prompt)fields.prompt=prompt;
  const session=reminders||draft.target==='session';
  if(!item||(!reminders&&(item.target!==draft.target||(session?item.sessionId!==draft.sessionId:item.cwd!==draft.cwd)))){
    fields.target=session?{kind:'session',sessionId:draft.sessionId}:{kind:draft.target,cwd:draft.cwd||undefined};
  }
  if(item&&(kind==='keep'||timingKey(draft)===timingKey(original)))return {problem:'',fields};
  const time=desktopClock(draft.time);
  if(['daily','weekly','at'].includes(kind)&&!time)return bad('time');
  if(kind==='daily')fields.timing={kind,time,timeZone};
  else if(kind==='weekly'){
    const weekdays=scheduleWeek(draft.weekdays).days;
    if(!weekdays.length)return bad('weekdays');
    fields.timing={kind,time,timeZone,weekdays};
  }else if(kind==='every'){
    const everySeconds=Number(draft.interval.trim())*draft.unit;
    if(!/^\d+$/.test(draft.interval.trim())||!Number.isSafeInteger(everySeconds)||everySeconds<60)return bad('interval');
    fields.timing={kind,everySeconds};
  }else if(kind==='at'){
    const day=draft.date.trim(),date=new Date(day+'T'+time+':00');
    if(!/^\d{4}-\d{2}-\d{2}$/.test(day)||!Number.isFinite(date.getTime())||localDay(date)!==day)return bad('date');
    if(date.getTime()<=now)return bad('past');
    fields.timing={kind,at:date.toISOString()};
  }else if(kind==='cron'){
    const parts=draft.cron.trim().split(/\s+/);
    if(parts.length!==5)return bad('cron');
    fields.timing={kind,expression:parts.join(' '),timeZone};
  }else return bad('time');
  return {problem:'',fields};
}
