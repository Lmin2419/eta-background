// HomeBackgroundTasks.kt and DesktopTaskCapsule.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {DeskState} from './desktopClient';
import type {LocalTaskRow} from '../../tasks/localTaskView';
import {activeDesktopTasks} from '../tasks/taskTabs';
import {reminds} from './desktopReminders';

export type DeskPrompt='approval'|'question'|'plan'|'';
export interface BackgroundTask {
  id:string;
  target:string;
  title:string;
  desktop:boolean;
  prompt:DeskPrompt;
}

export function taskLabel(title:string,limit:number):string{
  const label=title.split(/[\r\n]/).map(line=>line.trim()).find(Boolean)||'';
  return label.length>limit?label.slice(0,limit).replace(/[\ud800-\udbff]$/,'').trimEnd()+'…':label;
}
export function desktopPrompt(state:DeskState,id:string):DeskPrompt{
  const prefs=state.prefs;
  if(!state.online||state.cached||!prefs.enabled||!reminds(prefs,id))return '';
  if(prefs.approval&&state.approvals.some(a=>a.sessionId===id))return 'approval';
  const question=prefs.question?state.questions.find(q=>q.sessionId===id):undefined;
  return question?question.items.some(item=>item.review)?'plan':'question':'';
}
export function desktopBackground(state:DeskState,local:LocalTaskRow[],current:string):BackgroundTask[]{
  const items:BackgroundTask[]=local.map((row):BackgroundTask=>({
    id:'local:'+row.runId,target:row.conversationId,title:row.title,desktop:false,prompt:''
  }));
  for(const row of activeDesktopTasks(state)){
    if(row.id===current)continue;
    items.push({id:'desktop:'+row.id,target:row.id,title:row.title,desktop:true,prompt:desktopPrompt(state,row.id)});
  }
  const order=(task:BackgroundTask):number=>task.prompt==='approval'?0:task.prompt?1:2;
  return items.sort((a,b)=>order(a)-order(b));
}
