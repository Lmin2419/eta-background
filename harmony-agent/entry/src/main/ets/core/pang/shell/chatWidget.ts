// Adapted from ui/widget/ChatWidget.kt and ui/LauncherChatShortcuts.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { planProgress } from '../chat/planTool';
import type { Conversation, ConversationSummary } from '../../conversations';
export interface WidgetChat {id:string;title:string}
export interface WidgetState {
  active:number;task:string;recent:WidgetChat[];taskTitle?:string;
  finished?:'success'|'failed'|'attention';step?:number;total?:number;needsSetup?:boolean;
}
export type LauncherIntent='new_chat'|'voice'|'recent'|'tasks'|'common_tasks';

export function launcherIntent(value:unknown):LauncherIntent|undefined{
  return value==='new_chat'||value==='voice'||value==='recent'||value==='tasks'||value==='common_tasks'?value:undefined;
}
function title(value:string):string{
  return (value.split(/[\r\n]/).map(line=>line.trim()).find(Boolean)||'')
    .replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g,' ').slice(0,80).replace(/[\ud800-\udbff]$/,'');
}
// Old and interrupted preference writes must never supply arbitrary fields to FormKit.
export function readCachedWidget(raw:string):WidgetState|undefined{
  if(!raw)return undefined;
  try{
    const state=JSON.parse(raw) as WidgetState;
    if(!state||!Number.isSafeInteger(state.active)||state.active<0||typeof state.task!=='string'||
      !Array.isArray(state.recent)||state.recent.some(chat=>!chat||typeof chat.id!=='string'||!chat.id||
        typeof chat.title!=='string'))return undefined;
    const result:WidgetState={active:state.active,task:state.task,
      recent:state.recent.map(chat=>({id:chat.id,title:title(chat.title)}))};
    if(typeof state.taskTitle==='string')result.taskTitle=title(state.taskTitle);
    if(state.finished==='success'||state.finished==='failed'||state.finished==='attention')result.finished=state.finished;
    if(state.needsSetup===true)result.needsSetup=true;
    if(state.step!==undefined&&state.total!==undefined&&Number.isSafeInteger(state.step)&&
      Number.isSafeInteger(state.total)&&state.step>=0&&state.step<=state.total){
      result.step=state.step;result.total=state.total;
    }
    return result;
  }catch(_){return undefined;}
}
type WidgetSource=Pick<ConversationSummary,'id'|'title'|'count'|'archived'|'updatedAt'>;
/** The desktop receives a title, numeric step and terminal status only. Neither
 * the plan text nor the prompts, tool details or provider configuration leave the app. */
export function widgetState(chats:readonly WidgetSource[],active:(id:string)=>boolean):WidgetState{
  const visible=chats.filter(row=>!row.archived&&row.count>0).sort((a,b)=>b.updatedAt-a.updatedAt||a.id.localeCompare(b.id));
  const tasks=visible.filter(row=>active(row.id));
  const recent=visible.slice(0,3).map(row=>({id:row.id,title:title(row.title)}));
  return {active:tasks.length,task:tasks[0]?.id||'',recent};
}
export function projectChatWidget(chats:readonly Conversation[],active:(id:string)=>boolean,configured:boolean):WidgetState{
  const state=widgetState(chats.map(row=>({id:row.id,title:row.title,archived:row.archived,
    updatedAt:row.updatedAt,count:row.turns.length})),active);
  if(state.active){
    const row=chats.find(c=>c.id===state.task);
    if(!row)return state;
    state.taskTitle=title(row.title);
    const turn=row.turns[row.turns.length-1];
    const progress=turn?.status==='running'?planProgress(turn.steps):undefined;
    if(progress){state.step=progress.current;state.total=progress.total;}
    return state;
  }
  let newest=-1;
  for(const row of chats){
    if(row.archived||row.mode!=='chat')continue;
    const last=row.turns[row.turns.length-1];
    if(!last||!last.modelLabel.trim()||last.mode!=='chat'||last.status==='running')continue;
    const time=last.endedAt??last.startedAt;
    if(time<=newest)continue;
    newest=time;
    state.task=row.id;
    state.taskTitle=title(row.title);
    state.finished=last.status==='completed'?'success':last.status==='interrupted'?'attention':'failed';
  }
  if(!state.finished&&!configured)state.needsSetup=true;
  return state;
}
