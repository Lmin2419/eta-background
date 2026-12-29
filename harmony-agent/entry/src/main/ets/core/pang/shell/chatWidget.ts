// Adapted from ui/widget/ChatWidget.kt and ui/LauncherChatShortcuts.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationSummary } from '../../conversations';
export interface WidgetChat {id:string;title:string}
export interface WidgetState {active:number;task:string;recent:WidgetChat[]}
export type LauncherIntent='new_chat'|'voice'|'recent'|'tasks'|'common_tasks';

export function launcherIntent(value:unknown):LauncherIntent|undefined{
  return value==='new_chat'||value==='voice'||value==='recent'||value==='tasks'||value==='common_tasks'?value:undefined;
}
/** The desktop sees only titles and navigation IDs. Never include draft text,
 * previews, prompts, replies, credentials, attachment paths or tool details. */
export function widgetState(chats:ConversationSummary[],active:(id:string)=>boolean):WidgetState{
  const visible=chats.filter(row=>!row.archived&&row.count>0).sort((a,b)=>b.updatedAt-a.updatedAt);
  const tasks=visible.filter(row=>active(row.id));
  const recent=visible.slice(0,3).map(row=>({
    id:row.id,title:(row.title.split(/[\r\n]/).map(line=>line.trim()).find(Boolean)||'')
      .replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g,' ').slice(0,64).replace(/[\ud800-\udbff]$/,'')
  }));
  return {active:tasks.length,task:tasks[0]?.id||'',recent};
}
