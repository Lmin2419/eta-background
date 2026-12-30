// Ported from ui/components/HomeEmptyState.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SavedTask } from '../tasks/savedTasks';
import { DesktopReferenceRow } from '../desktop/desktopReference';
import { ConversationSummaryUi } from '../../eta/conversationDrawer';
import { ShellState } from '../../foundation/controller';

export interface HomeWorkbenchRows {
  recent:ConversationSummaryUi[];
  running:ConversationSummaryUi[];
  runningCount:number;
}

export function homeWorkbenchRows(state:ShellState):HomeWorkbenchRows {
  const result:HomeWorkbenchRows={recent:[],running:[],runningCount:0};
  const chat=state.chat;
  if(!state.ready||chat.active||chat.rows.length||chat.projectId||chat.characterName)return result;
  const stories=new Set(state.conversations.filter(item=>item.isCharacter).map(item=>item.id));
  const visible:ConversationSummaryUi[]=[];
  for(const group of state.paneGroups){
    if(group.section==='Archived')continue;
    for(const row of group.items){
      if(row.id===chat.id||row.isArchived||!row.title.trim()||stories.has(row.id))continue;
      visible.push(row);
    }
  }
  // Recency here is independent of the drawer's pinned section. The three-row
  // window is Android's WorkbenchRows. History itself remains unbounded.
  visible.sort((a,b)=>b.updatedAtMillis-a.updatedAtMillis);
  const running=visible.filter(row=>row.isActiveRun);
  return {recent:visible.slice(0,3),running:running.slice(0,3),runningCount:running.length};
}

export function workbenchVisible(state:ShellState):boolean{
  const chat=state.chat;
  return state.ready&&!chat.active&&!chat.rows.length&&!chat.projectId&&!chat.characterName&&
    (!!chat.explicitBlank||state.conversations.some(row=>row.id!==chat.id&&!row.archived&&!row.isCharacter&&row.count>0));
}
export function suggestionAllowed(state:ShellState):boolean{
  return workbenchVisible(state)&&!state.busy&&!state.chat.input&&!state.chat.attachments?.length&&!state.chat.messageEdit;
}

export function homeTasks(tasks:SavedTask[]):SavedTask[]{
  return tasks.slice().sort((a,b)=>(a.homeOrder??Infinity)-(b.homeOrder??Infinity)).slice(0,2);
}
export function homeDesktopRuns(rows:DesktopReferenceRow[],online:boolean):DesktopReferenceRow[]{
  if(!online)return [];
  return rows.filter(row=>row.busy&&!row.archived&&!row.subagent);
}

// HomeBackgroundTasks.kt lists local tasks first and uses the plugin's session
// order. WorkbenchRows is one shared window, independent of the task centre.
export interface HomeRunRow {id:string;title:string;desktop:boolean;}
export interface HomeRunList {items:HomeRunRow[];more:boolean;}
export function combinedHomeRuns(local:HomeWorkbenchRows,remote:DesktopReferenceRow[]):HomeRunList{
  const items:HomeRunRow[]=local.running.map(item=>({id:item.id,title:item.title,desktop:false}));
  for(const item of remote){
    if(items.length>=3)break;
    items.push({id:item.id,title:item.title,desktop:true});
  }
  return {items,more:local.runningCount+remote.length>3};
}
