// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/TurnProcessFold.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentTimelineEntry, TimelineWorkProcess } from './agentChatTimelineEntries';
import { AgentChatMessageUi } from './model/conversation';

/**
 * Fold only the presentation, before long replies are split into display pages.
 * Keep singleton work cards intact: tapping them must expose the steps directly.
 * A compound turn restores its original work and Markdown rows when expanded.
 */
export function foldFinishedTurns(
  entries:AgentTimelineEntry[], latestTurnRunning:boolean, expandedKeys:ReadonlySet<string>,
  previous:AgentTimelineEntry[]=[], boundaryIds:ReadonlySet<string>=new Set<string>(),
  revealId:string=''
):AgentTimelineEntry[] {
  if(!entries.some(entry=>entry.kind==='work'))return entries;
  const starts:number[]=[];
  for(let i=0;i<entries.length;i++){
    const entry=entries[i];
    if(entry.kind==='message'&&(entry.message.kind==='user'||boundaryIds.has(entry.message.id)))starts.push(i);
  }
  if(!starts.length)return entries;
  const old=new Map<string,TimelineWorkProcess>();
  for(const entry of previous)if(entry.kind==='work'&&entry.foldedTurn!==undefined)old.set(entry.key,entry);
  const out=entries.slice(0,starts[0]);
  for(let i=0;i<starts.length;i++){
    const start=starts[i],end=starts[i+1]??entries.length;
    out.push(entries[start]);
    let last=-1;
    if(!latestTurnRunning||i!==starts.length-1){
      for(let j=end-1;j>start;j--){
        const entry=entries[j];
        if(entry.kind==='message'&&entry.message.kind==='assistant'){
          if(!entry.message.isStreaming)last=j;
          break;
        }
      }
    }
    const messages:AgentChatMessageUi[]=[];
    // A pinned review marker already stays outside the process. Counting
    // it as foldable content would replace a single open work row on
    // completion, throwing away its expansion and nesting it on reopen.
    let foldable=0;
    let reveal=false;
    for(let j=start+1;j<last;j++){
      const entry=entries[j];
      if(!(entry.kind==='message'&&entry.message.kind==='notice'&&entry.message.keepVisible))foldable++;
      if(entry.kind==='work')for(const message of entry.messages)messages.push(message);
      else if(entry.message.id===revealId)reveal=true;
    }
    if(!messages.length||foldable===1){
      for(let j=start+1;j<end;j++)out.push(entries[j]);
      continue;
    }
    const key='turn-'+entries[start+1].key;
    const expanded=reveal||expandedKeys.has(key);
    const prior=old.get(key);
    out.push(prior&&prior.foldedTurn===expanded&&prior.messages.length===messages.length&&
      prior.messages.every((message,index)=>message===messages[index])?
      prior:{kind:'work',key,messages,foldedTurn:expanded});
    for(let j=start+1;j<end;j++){
      const entry=entries[j];
      if(j>=last||expanded||entry.kind==='message'&&entry.message.kind==='notice'&&entry.message.keepVisible)out.push(entry);
    }
  }
  return out;
}
