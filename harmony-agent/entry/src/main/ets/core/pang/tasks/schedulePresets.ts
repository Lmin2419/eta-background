// ScheduledTaskModels.kt / ScheduledTaskPresets @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {newTask,TaskDraft} from './scheduledTasks';

export const schedulePresets=['evening_briefing','morning_digest','web_watcher','weekly_review'];
export function schedulePreset(argument:string):string{
  const key=argument.startsWith('preset:')?argument.slice(7):'';
  return schedulePresets.includes(key)?key:'';
}
/** Never write a task while opening a template. A draft has no database ID. */
export function presetDraft(key:string,name:string,prompt:string):TaskDraft{
  if(!schedulePresets.includes(key))throw Error('无效任务模板');
  const draft=newTask(),schedule=draft.schedule;
  draft.name=name;draft.prompt=prompt;
  draft.session=key==='web_watcher'?'isolated':'dedicated';
  draft.delivery=key==='web_watcher'?'on_change':'always';
  draft.webTools=key!=='weekly_review';draft.mcpTools=key==='morning_digest';
  schedule.interval=120;
  if(key==='weekly_review'){schedule.kind='weekly';schedule.hour=21;schedule.days=[7];}
  if(key==='morning_digest'){schedule.kind='weekdays';schedule.hour=8;}
  if(key==='evening_briefing'){schedule.kind='daily';schedule.hour=22;}
  if(key==='web_watcher')schedule.kind='interval';
  return draft;
}
