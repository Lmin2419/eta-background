// Ported from agent/runtime/{StartupTrace,LocalCrashLog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LocalExitCategory } from './localReport';

export type HealthKind='anr'|'native'|'js'|'low_memory'|'resource';
export interface Incident {
  time:number; kind:HealthKind; observed?:boolean; uptimeMs?:number; code?:number;
}
// StartupGuard.kt: memory pressure and ordinary resource reclamation are not crashes.
export function unseenCrashTime(rows:Incident[],seen:number,now:number):number{
  let latest=0;
  for(const row of rows){
    if(row.kind!=='js'&&row.kind!=='native'&&row.kind!=='anr')continue;
    if(row.time>seen&&row.time<=now&&now-row.time<=72*60*60*1000)latest=Math.max(latest,row.time);
  }
  return latest;
}
export interface TimedStep { step:string; elapsed:number }
export interface StartTiming {
  time:number; cold:boolean; total:number; process:number; activity:number; frame:number;
  slow:TimedStep[];
}
export interface HealthHistory {
  starts:StartTiming[]; incidents:Incident[]; clearedAt:number;
}
export interface HealthStore {
  read:()=>string;
  write:(value:string)=>void;
}
export interface StartMarks {
  process:number; initialized:number; window:number; frame:number; first:boolean; time:number;
  steps:TimedStep[];
}
const allowed=['prefs','root','appearance','content','guard','fonts'];
const categories:HealthKind[]=['js','anr','native','low_memory','resource'];
function nonNegative(n:number):boolean{return Number.isSafeInteger(n)&&n>=0;}

export function startupTiming(mark:StartMarks):StartTiming|undefined{
  if(mark.window<=0||mark.frame<mark.window||!nonNegative(mark.time))return undefined;
  const cold=mark.first&&mark.process>0&&mark.initialized>=mark.process&&
    mark.window>=mark.initialized&&mark.window-mark.initialized<=2000;
  const frame=mark.frame-mark.window;
  const total=cold?mark.frame-mark.process:frame;
  if(!nonNegative(total)||total>30000)return undefined;
  const slow=cold?mark.steps.filter(t=>allowed.includes(t.step)&&nonNegative(t.elapsed)&&t.elapsed>=5)
    .sort((a,b)=>b.elapsed-a.elapsed).slice(0,3).map(t=>({step:t.step,elapsed:t.elapsed})):[];
  return {time:mark.time,cold,total,frame,process:cold?mark.initialized-mark.process:0,
    activity:cold?mark.window-mark.initialized:0,slow};
}
export function coldMedian(starts:StartTiming[]):number|undefined{
  const times=starts.filter(t=>t.cold).map(t=>t.total).sort((a,b)=>a-b);
  return times.length<3?undefined:times[Math.floor(times.length/2)];
}
export function exitKind(reason:LocalExitCategory|undefined):HealthKind|undefined{
  switch(reason){
    case 'nativeCrash':return 'native';
    case 'jsError':return 'js';
    case 'notResponding':return 'anr';
    case 'resourceControl':return 'resource';
    default:return undefined;
  }
}
export function healthHistory():HealthHistory{return {starts:[],incidents:[],clearedAt:0};}
function cleaned(row:Incident):Incident{
  if(!nonNegative(row.time)||!categories.includes(row.kind))throw Error('Invalid exit record');
  const out:Incident={time:row.time,kind:row.kind,observed:row.observed===true};
  if(typeof row.code==='number'&&nonNegative(row.code)&&row.code>0&&typeof row.uptimeMs==='number'&&nonNegative(row.uptimeMs)){
    out.uptimeMs=row.uptimeMs;
    out.code=row.code;
  }
  return out;
}
function decode(value:string):HealthHistory{
  if(!value)return healthHistory();
  const raw=JSON.parse(value) as HealthHistory;
  if(!Array.isArray(raw.starts)||!Array.isArray(raw.incidents)||!nonNegative(raw.clearedAt))throw Error('Invalid history');
  const starts=raw.starts.map(t=>{
    if(![t.time,t.total,t.process,t.activity,t.frame].every(nonNegative)||t.total>30000||
      t.process+t.activity+t.frame!==t.total||typeof t.cold!=='boolean'||!Array.isArray(t.slow))throw Error('Invalid timing');
    const slow=t.slow.filter(step=>allowed.includes(step.step)&&nonNegative(step.elapsed))
      .map(step=>({step:step.step,elapsed:step.elapsed}));
    return {time:t.time,cold:t.cold,total:t.total,process:t.process,activity:t.activity,frame:t.frame,slow};
  });
  return {starts,incidents:raw.incidents.map(cleaned),clearedAt:raw.clearedAt};
}
// Synchronous app-private store. No log messages, file paths, stack frames,
// user-supplied strings, or identifiers cross this boundary.
export class RuntimeHistory {
  constructor(private store:HealthStore){}
  read():HealthHistory{return decode(this.store.read());}
  clear(now:number):void{
    const history=this.read();
    history.incidents=[];
    history.clearedAt=Math.max(history.clearedAt,now);
    this.store.write(JSON.stringify(history));
  }
  addStartup(row:StartTiming):void{
    const history=this.read();
    history.starts=[row,...history.starts].slice(0,10);
    this.store.write(JSON.stringify(decode(JSON.stringify(history))));
  }
  addIncident(incident:Incident):void{
    const row=cleaned(incident), history=this.read();
    if(row.time<=history.clearedAt)return;
    const rows=history.incidents;
    if(rows.some(t=>t.kind===row.kind&&t.time===row.time&&t.observed===row.observed))return;
    // Launch-time fallback can be replaced by the timestamped OS record for
    // this exit. A previously cleared incident must never be repopulated.
    if(!row.observed){
      const index=rows.findIndex(t=>t.observed&&t.time>=row.time&&
        (t.kind===row.kind||t.kind==='resource'&&row.kind==='low_memory')&&
        !history.starts.some(start=>start.time>row.time&&start.time<t.time));
      if(index>=0)rows.splice(index,1);
    }
    history.incidents=[row,...rows].sort((a,b)=>b.time-a.time).slice(0,30);
    this.store.write(JSON.stringify(history));
  }
}
