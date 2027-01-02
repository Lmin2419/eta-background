// Ported from agent/scheduler/{ScheduledTaskScheduleCalculator,ScheduledTaskChains}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { networkName } from './wifiSchedule';
export type Trigger='once'|'daily'|'weekdays'|'weekly'|'interval'|'cron'|'wifi';
export const triggers:Trigger[]=['once','daily','weekdays','weekly','interval','cron','wifi'];
export interface Schedule {
  kind:Trigger;
  ssid?:string;
  cooldown?:number;
  charging?:boolean;
  once:number;
  hour:number;
  minute:number;
  days:number[];
  interval:number;
  cron:string;
  quiet:boolean;
  start:number;
  end:number;
  catchUp:boolean;
  window:number;
}
export function defaultSchedule(now:number):Schedule{
  return {kind:'daily',once:Math.ceil((now+3600000)/60000)*60000,hour:9,minute:0,
    days:[1,2,3,4,5],interval:60,cron:'0 9 * * 1-5',quiet:false,start:1380,end:450,catchUp:true,window:180};
}
export function parseTime(raw:string):number{
  const m=/^(\d{1,2}):(\d{2})$/.exec(raw.trim());
  if(!m||+m[1]>23||+m[2]>59)throw Error('时间请填 00:00 到 23:59');
  return +m[1]*60+ +m[2];
}
export function timeLabel(mins:number):string{
  return String(Math.floor(mins/60)).padStart(2,'0')+':'+String(mins%60).padStart(2,'0');
}
export function dateLabel(ms:number):string{
  const d=new Date(ms);
  return [d.getFullYear(),d.getMonth()+1,d.getDate()].map(n=>String(n).padStart(2,'0')).join('-')+' '+timeLabel(d.getHours()*60+d.getMinutes());
}
export function parseDateTime(raw:string):number{
  const m=/^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})$/.exec(raw.trim());
  if(m){
    const value=new Date(+m[1],+m[2]-1,+m[3],+m[4],+m[5]).getTime();
    if(dateLabel(value)===raw.trim())return value;
  }
  throw Error('请填写有效日期和时间，例如 2028-12-01 09:00');
}
function field(raw:string,min:number,max:number):number[]{
  const values=new Set<number>();
  for(const part of raw.split(',')){
    const m=/^(\*|\d+)(?:-(\d+))?(?:\/(\d+))?$/.exec(part);
    if(!m||m[1]==='*'&&m[2])throw Error('Cron 字段无效');
    const from=m[1]==='*'?min:+m[1],to=m[2]?+m[2]:m[1]==='*'||m[3]?max:from,step=m[3]?+m[3]:1;
    if(!Number.isSafeInteger(step)||step<1||from<min||to>max||from>to)throw Error('Cron 字段超出范围');
    for(let i=from;i<=to;i+=step)values.add(i);
  }
  return [...values].sort((a,b)=>a-b);
}
export function parseCron(raw:string){
  const f=raw.trim().split(/\s+/);
  if(f.length!==5)throw Error('Cron 需要 5 段，按分、时、日、月、周填写');
  const minutes=field(f[0],0,59),hours=field(f[1],0,23),days=field(f[2],1,31);
  const months=field(f[3],1,12),week=field(f[4],0,7).map(v=>v%7);
  return {minutes,hours,matches:(d:Date)=>{
    const day=days.includes(d.getDate()),weekday=week.includes(d.getDay());
    return months.includes(d.getMonth()+1)&&(f[2]==='*'?weekday:f[4]==='*'?day:day||weekday);
  }};
}
function quietAt(s:Schedule,n:number):boolean{
  if(!s.quiet||s.start===s.end)return false;
  return s.start<s.end?n>=s.start&&n<s.end:n>=s.start||n<s.end;
}
function quiet(s:Schedule,t:number):boolean{
  const d=new Date(t);return quietAt(s,d.getHours()*60+d.getMinutes());
}
function integer(n:number,min:number,max:number):boolean{return Number.isInteger(n)&&n>=min&&n<=max;}
/** Uses the device calendar so a daily task keeps its wall time at DST boundaries. */
export function nextRun(s:Schedule,after:number):number|null{
  if(!triggers.includes(s.kind)||!integer(s.start,0,1439)||!integer(s.end,0,1439)||!integer(s.window,5,1440))throw Error('请检查免打扰时间和补跑窗口（5 至 1440 分钟）');
  if(s.kind==='wifi'){
    if(!networkName(s.ssid))throw Error('请填写 Wi-Fi 名称');
    if(!integer(s.cooldown??30,0,1440))throw Error('请选择事件间隔');
    return null;
  }
  if(s.kind==='once')return Number.isFinite(s.once)&&s.once>after?s.once:null;
  if(s.kind==='interval'){
    if(!integer(s.interval,5,10080))throw Error('间隔须为 5 至 10080 分钟');
    for(let i=1;i<=289;i++){
      const t=after+i*s.interval*60000;
      if(!quiet(s,t))return t;
    }
    return null;
  }
  if(!integer(s.hour,0,23)||!integer(s.minute,0,59))throw Error('请选择有效的时间');
  if(s.kind==='weekly'&&(!s.days.length||s.days.some(d=>!integer(d,1,7))))throw Error('请至少选择一天');
  const cron=s.kind==='cron'?parseCron(s.cron):null;
  const times:number[]=[];
  for(const h of cron?.hours||[s.hour])for(const m of cron?.minutes||[s.minute])if(!cron||!quietAt(s,h*60+m))times.push(h*60+m);
  if(!times.length)return null;
  const d=new Date(after);d.setHours(0,0,0,0);
  for(let i=0;i<=(cron?1464:366);i++,d.setDate(d.getDate()+1)){
    const weekday=d.getDay()||7;
    if(cron&&!cron.matches(d)||s.kind==='weekly'&&!s.days.includes(weekday)||s.kind==='weekdays'&&weekday>5)continue;
    for(const n of times){
      // Construct from the calendar date instead of adding elapsed hours.
      // Date takes the earlier occurrence of a repeated local minute, and
      // rolls a gap forward for daily/weekly schedules. Cron skips gaps.
      const candidate=new Date(d.getFullYear(),d.getMonth(),d.getDate(),Math.floor(n/60),n%60);
      if(cron&&(candidate.getDate()!==d.getDate()||candidate.getHours()*60+candidate.getMinutes()!==n))continue;
      const t=candidate.getTime();
      if(t>after&&!quiet(s,t))return t;
    }
  }
  return null;
}
export type MisfireReason='SKIP_QUIET'|'SKIP_OVERLAP'|'SKIP_POLICY'|'SKIP_WINDOW';
export function misfireReason(s:Schedule,at:number,now:number,running=false):MisfireReason|''{
  if(s.kind!=='once'&&quiet(s,now))return 'SKIP_QUIET';
  if(running)return 'SKIP_OVERLAP';
  if(now-at<=120000)return '';
  if(!s.catchUp)return 'SKIP_POLICY';
  return now-at<=s.window*60000?'':'SKIP_WINDOW';
}
export function shouldRun(s:Schedule,at:number,now:number):boolean{
  return at<=now&&!misfireReason(s,at,now);
}
export function checkChain(rows:{id:string;then:string}[]):void{
  const links=new Map(rows.map(t=>[t.id,t.then]));
  for(const row of rows){
    const visited=new Set<string>();let id=row.id;
    while(id){
      if(!links.has(id))throw Error('后续任务已删除');
      if(visited.has(id))throw Error('不能让任务循环执行');
      visited.add(id);if(visited.size>5)throw Error('一条任务链最多 5 步');
      id=links.get(id)!;
    }
  }
}
