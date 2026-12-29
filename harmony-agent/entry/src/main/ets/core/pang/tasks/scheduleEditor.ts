// Ported from ScheduledTaskEditorScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {Schedule,nextRun,parseDateTime,parseTime} from './schedule';

export interface ScheduleFields {
  plan:Schedule;
  once:string;
  interval:string;
  time:string;
  start:string;
  end:string;
  windowMinutes:string;
}

export interface SchedulePreview {
  at:number|null;
  issue:string;
}

/** A preview must never modify the last valid draft or arm a reminder. */
export function editedSchedule(fields:ScheduleFields):Schedule{
  const plan={...fields.plan,days:fields.plan.days.slice()};
  if(plan.kind==='once')plan.once=parseDateTime(fields.once);
  else if(plan.kind==='interval')plan.interval=Number(fields.interval);
  else if(plan.kind!=='cron'&&plan.kind!=='wifi'){
    const mins=parseTime(fields.time);plan.hour=Math.floor(mins/60);plan.minute=mins%60;
  }
  if(plan.quiet){plan.start=parseTime(fields.start);plan.end=parseTime(fields.end);}
  if(plan.catchUp)plan.window=Number(fields.windowMinutes);
  return plan;
}

export function previewSchedule(fields:ScheduleFields,now:number):SchedulePreview{
  try{return {at:nextRun(editedSchedule(fields),now),issue:''};}
  catch(error){return {at:null,issue:error instanceof Error?error.message:''};}
}
