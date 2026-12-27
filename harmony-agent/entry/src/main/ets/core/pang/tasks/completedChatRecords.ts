// Read-only local subset of Android ui/screens/tasks/TaskPresentation.kt @ bc970716.
// Input contains only authoritative already-persisted metadata: no request/reply/error/tool payloads.
import { renderKey } from '../../eta/renderKey';
export type CompletedChatStatus='completed'|'stopped'|'failed'|'interrupted';
export interface LocalChatRecordMetadata {
  conversationId:string; runId:string; title:string; mode:string; status:string;
  startedAt:number|null; endedAt:number|null;
}
export interface CompletedLocalChatRecord {
  conversationId:string;runId:string;title:string;status:CompletedChatStatus;completedAt:number|null;durationMs:number|null;
}
const MAX_ROWS=20;
function knownTime(value:number|null):number|null {
  return typeof value==='number'&&Number.isSafeInteger(value)&&value>=0&&value<=8640000000000000?value:null;
}
function terminal(status:string):CompletedChatStatus|null {
  switch(status){case 'completed':case 'stopped':case 'failed':case 'interrupted':return status;default:return null;}
}
export function localChatRecordKey(row:CompletedLocalChatRecord):string{return row.conversationId.length+':'+row.conversationId+row.runId;}
/** Read-only row identity for ArkUI: rebuild whenever the displayed metadata changes,
 * without changing the durable conversation/run identity used by selection. */
export function localChatRecordRenderKey(row:CompletedLocalChatRecord):string {
  return renderKey(localChatRecordKey(row), [row.title,row.status,row.completedAt,row.durationMs]);
}

/** Latest twenty, known end-time first; missing time is not the current time. A recovery
 * marks interrupted at reopening, not necessarily the actual termination instant. */
export function completedLocalChatRecords(metadata:LocalChatRecordMetadata[]|null):CompletedLocalChatRecord[]|null {
  if(!Array.isArray(metadata)||metadata.length>10000)return null;
  const rows:CompletedLocalChatRecord[]=[];const seen=new Set<string>();
  for(const m of metadata){
    if(!m||typeof m.mode!=='string'||typeof m.status!=='string')return null;
    if(m.mode!=='chat'||m.status==='running')continue;
    const status=terminal(m.status);if(!status||typeof m.conversationId!=='string'||!m.conversationId||m.conversationId.length>128||
      typeof m.runId!=='string'||!m.runId||m.runId.length>128||typeof m.title!=='string'||m.title.length>80)return null;
    const end=status==='interrupted'?null:knownTime(m.endedAt),start=knownTime(m.startedAt);
    const elapsed=end!==null&&start!==null&&end>=start&&Number.isSafeInteger(end-start)?end-start:null;
    const row:CompletedLocalChatRecord={conversationId:m.conversationId,runId:m.runId,title:m.title,status,completedAt:end,durationMs:elapsed};
    const key=localChatRecordKey(row);if(seen.has(key))return null;seen.add(key);rows.push(row);
  }
  return rows.sort((a,b)=>(b.completedAt??-1)-(a.completedAt??-1)).slice(0,MAX_ROWS);
}
export function localChatElapsedLabel(durationMs:number|null):string|null {
  if(durationMs===null||!Number.isSafeInteger(durationMs)||durationMs<0)return null;
  const sec=Math.floor(durationMs/1000);return Math.floor(sec/60)+':'+String(sec%60).padStart(2,'0');
}

/** Caller must re-read actual live metadata immediately before the explicit local navigation.
 * No model call, send, retry, external target, or scheduler exists here. */
export function resolveCompletedChatSelection(row:CompletedLocalChatRecord,fresh:CompletedLocalChatRecord[]|null,busy:boolean):string|null {
  if(busy||!fresh)return null;
  const matching=fresh.filter(x=>x.conversationId===row.conversationId&&x.runId===row.runId&&x.status===row.status);
  return matching.length===1?matching[0].conversationId:null;
}
