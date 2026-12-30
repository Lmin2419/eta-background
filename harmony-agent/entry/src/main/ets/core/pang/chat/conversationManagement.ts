// Ported from ui/app/AgentAppState.kt and ui/components/ConversationPanePanel.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Conversation,ConversationDocument } from '../../conversations';
export type ConversationChange='archive'|'unarchive'|'pin'|'unpin'|'move';
export interface ConversationChangeResult {ids:string[];skipped:number;at:number}
export interface TrashIdentity {id:string;deletedAt:number}
export interface TrashRow extends TrashIdentity {title:string}
export interface TrashedConversation extends Conversation {deletedAt:number}
export const TRASH_RETENTION_MS=30*24*60*60*1000;

/** Active and recently deleted rows share message storage. The deletedAt marker
 * lives on the header so trash/restore never rewrites an entire long transcript. */
export function durableChatRows(document:ConversationDocument):Conversation[]{
  return document.recentlyDeleted?.length?document.conversations.concat(document.recentlyDeleted):document.conversations;
}
export function separateTrash(rows:Conversation[]):Pick<ConversationDocument,'conversations'|'recentlyDeleted'>{
  const conversations:Conversation[]=[],recentlyDeleted:TrashedConversation[]=[];
  for(const c of rows){
    if(!('deletedAt' in c))conversations.push(c);
    else{
      if(typeof c.deletedAt!=='number'||!Number.isSafeInteger(c.deletedAt)||c.deletedAt<0)throw Error('会话删除时间无效');
      recentlyDeleted.push(c as TrashedConversation);
    }
  }
  return recentlyDeleted.length?{conversations,recentlyDeleted}:{conversations};
}
export function changeConversations(next:ConversationDocument,ids:readonly string[],kind:ConversationChange,
  at:number,blocked:(id:string)=>boolean,projectId?:string|null,expectedArchive?:number):ConversationChangeResult{
  const selected=new Set(ids),applied:string[]=[];
  if(kind==='move'&&projectId!==null&&!next.projects?.some(p=>p.id===projectId))throw Error('项目不存在');
  let skipped=0;
  next.conversations=next.conversations.map(current=>{
    if(!selected.has(current.id))return current;
    if(kind==='archive'&&current.archived||kind==='unarchive'&&(!current.archived||expectedArchive!==undefined&&current.archivedAt!==expectedArchive)||
      (kind==='pin'||kind==='unpin')&&current.archived)return current;
    if(blocked(current.id)||current.turns.some(t=>t.status==='running')){skipped++;return current;}
    const c={...current};
    if(kind==='archive'){
      c.archived=true;c.archivedAt=at;delete c.pinned;delete c.pinnedAt;
    }else if(kind==='unarchive'){delete c.archived;delete c.archivedAt;}
    else if(kind==='pin'){c.pinned=true;c.pinnedAt=at;}
    else if(kind==='unpin'){delete c.pinned;delete c.pinnedAt;}
    else if(kind==='move'){
      if(projectId)c.projectId=projectId;else delete c.projectId;
    }else throw Error('会话操作无效');
    applied.push(c.id);return c;
  });
  if(kind==='archive'&&applied.includes(next.selectedId))next.selectedId=next.conversations.find(c=>!c.archived)?.id||'';
  return {ids:applied,skipped,at};
}
export function trashConversations(next:ConversationDocument,ids:readonly string[],at:number):void{
  const selected=new Set(ids),targets=next.conversations.filter(c=>selected.has(c.id));
  if(targets.length!==selected.size||!targets.length||targets.some(c=>c.turns.some(t=>t.status==='running')))throw Error('会话已变化，请重试');
  next.recentlyDeleted=[...(next.recentlyDeleted||[]),...targets.map(c=>({...c,deletedAt:at}))];
  next.conversations=next.conversations.filter(c=>!selected.has(c.id));
  if(selected.has(next.selectedId))next.selectedId=next.conversations.find(c=>!c.archived)?.id||next.conversations[0]?.id||'';
}
export function updateTrash(next:ConversationDocument,targets:readonly TrashIdentity[],restore:boolean):TrashedConversation[]{
  const expected=new Map(targets.map(t=>[t.id,t.deletedAt]));
  const rows=next.recentlyDeleted||[],retained:TrashedConversation[]=[],changed:TrashedConversation[]=[];
  for(const row of rows){
    if(expected.get(row.id)!==row.deletedAt){retained.push(row);continue;}
    if(next.conversations.some(c=>c.id===row.id))throw Error('会话标记冲突');
    if(restore){
      const {deletedAt,...c}=row;
      if(c.projectId&&!next.projects?.some(p=>p.id===c.projectId))delete c.projectId;
      next.conversations.push(c);
    }
    changed.push(row);
  }
  if(retained.length)next.recentlyDeleted=retained;else delete next.recentlyDeleted;
  if(restore&&!next.selectedId)next.selectedId=next.conversations[0]?.id||'';
  return changed;
}

// Deleting the selection removes its controls and can start dialog teardown
// before the persistence promise returns. A closing modal still owns taps.
export class PaneDeleteFeedback {
  private didSave=false;
  private didDismiss=false;
  private delivered=false;
  private readonly notify:()=>void;
  constructor(notify:()=>void){this.notify=notify;}
  saved():void{this.didSave=true;this.tryNotify();}
  dismissed():void{this.didDismiss=true;this.tryNotify();}
  private tryNotify():void{
    if(this.didSave&&this.didDismiss&&!this.delivered){
      this.delivered=true;
      this.notify();
    }
  }
}
