// Adapted from ui/app/SelectedMessageDeletion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatTurn,Conversation } from '../../conversations';
import type { ConversationMessage } from '../../eta/model/conversation';
import type { LegacyContextCheckpoint } from '../../eta/context/legacyContextCheckpoint';
import { decodeContextSnapshot,encodeContextSnapshot } from '../../eta/context/agentContextSession';
import { decodeTranscript,encodeTranscript } from '../../eta/storage/conversationCodec';

export type DeleteSelectedResult='Saved'|'Changed'|'Unmapped'|'WriteFailed';
export interface SelectedDeletion {
  turns:ChatTurn[];
  checkpoint?:LegacyContextCheckpoint;
}
interface Row {id:string;role:'user'|'assistant';text:string;chosen:boolean}

// Saved Android checkpoints can have a separate journal. Match every chosen
// message independently in each transcript and never change compressed history.
function removedTranscript(source:ConversationMessage[],rows:Row[]):ConversationMessage[]|null{
  if(source.some(m=>m.contextSummary||m.compactionArchiveId||m.compactedUserTurns!==0||m.summaryThroughUserTurn!==0))return null;
  const owners=new Map<string,number>();
  source.forEach((m,index)=>{if(m.messageId)owners.set(m.messageId,owners.has(m.messageId)?-1:index);});
  // Several rendered pieces may refer to one model reply. Count prefix
  // owners once, before resolving selected rows, even on a large selection.
  const assistantOwners=new Map<string,number>();
  for(const row of rows)if(row.role==='assistant'){
    let id=row.id;
    while(id){
      if(owners.has(id))assistantOwners.set(id,(assistantOwners.get(id)||0)+1);
      const separator=id.lastIndexOf('-');
      if(separator<0)break;
      id=id.slice(0,separator);
    }
  }
  const aligned=source.length===rows.length&&source.every((m,i)=>m.role===rows[i].role&&m.content===rows[i].text&&
    (!m.messageId||rows[i].id===m.messageId||(m.role==='assistant'&&rows[i].id.startsWith(m.messageId+'-'))));
  const remove=new Set<number>();
  for(let i=0;i<rows.length;i++){
    const row=rows[i];if(!row.chosen)continue;
    const index=owners.get(row.id)??(aligned?i:-1);
    if(index<0||remove.has(index))return null;
    const m=source[index];
    if(m.role!==row.role||m.content!==row.text||m.contentJson||m.toolCallsJson||m.toolCallId||m.reasoningContent)return null;
    if(m.messageId&&owners.get(m.messageId)!==index)return null;
    if(m.messageId&&row.role==='assistant'&&assistantOwners.get(m.messageId)!==1)return null;
    remove.add(index);
  }
  const retained=source.filter((_m,i)=>!remove.has(i));
  return !retained.length&&rows.some(row=>!row.chosen)?null:retained;
}

function reviseCheckpoint(c:Conversation,ids:Set<string>,retained:Set<string>):LegacyContextCheckpoint|null|undefined{
  const cp=c.modelCheckpoint;
  if(!cp)return undefined;
  if(cp.omittedTurns!==0||cp.sourceTurnIds.some((id,i)=>id!==c.turns[i]?.id))return null;
  const rows:Row[]=[];
  for(let i=0;i<cp.sourceTurnIds.length;i++){
    const turn=c.turns[i],user=turn.id+'-user',assistant=turn.id+'-assistant';
    if(!turn.deletedUser)rows.push({id:user,role:'user',text:turn.request,chosen:ids.has(user)});
    if(turn.reply)rows.push({id:assistant,role:'assistant',text:turn.reply,chosen:ids.has(assistant)});
  }
  const snapshot=decodeContextSnapshot(cp.snapshot);
  if(!snapshot)return null;
  const messages=removedTranscript(snapshot.messages,rows);
  if(!messages)return null;
  const journal=cp.journalJson?decodeTranscript(cp.journalJson):[];
  const revisedJournal=journal.length?removedTranscript(journal,rows):[];
  if(!revisedJournal||journal.length&&!revisedJournal.length&&messages.length)return null;
  const sourceTurnIds=cp.sourceTurnIds.filter(id=>retained.has(id));
  if(!sourceTurnIds.length)return messages.length||revisedJournal.length?null:undefined;
  const deletedUsers=rows.filter(r=>r.chosen&&r.role==='user').length;
  const removed=snapshot.messages.length-messages.length;
  return {...cp,sourceTurnIds,snapshot:encodeContextSnapshot({...snapshot,messages,
    consumedUserTurns:Math.max(0,snapshot.consumedUserTurns-deletedUsers),
    coveredUserTurns:Math.max(0,snapshot.coveredUserTurns-deletedUsers),
    consumedTranscriptMessages:snapshot.consumedTranscriptMessages===null?null:Math.max(0,snapshot.consumedTranscriptMessages-removed)}),
    ...(cp.journalJson!==undefined?{journalJson:encodeTranscript(revisedJournal)}:{})};
}

/** The repository retains one private metadata anchor per turn. Erase only
 * the chosen body. Never truncate later messages, including the other speaker
 * of the same turn. Untouched turns keep their lazy storage identities. */
export function selectedMessageDeletion(c:Conversation,selected:readonly string[]):SelectedDeletion|null{
  const ids=new Set(selected);
  if(!c.id||c.id.startsWith('archive-')||c.mode!=='chat'||c.story||!ids.size||ids.size!==selected.length||ids.has(''))return null;
  const turns:ChatTurn[]=[],retained=new Set<string>(),seen=new Set<string>();
  let matched=0;
  for(const t of c.turns){
    if(t.status==='running'||seen.has(t.id))return null;
    seen.add(t.id);
    const user=ids.has(t.id+'-user'),assistant=ids.has(t.id+'-assistant');
    if(!user&&!assistant){turns.push(t);retained.add(t.id);continue;}
    if(t.status!=='completed'||t.mode!=='chat'||t.steps.length||t.supplements?.length||t.attachments?.length||
      t.contextNote||t.notice||assistant&&(!t.reply||t.deletedAssistant||t.reasoning)||user&&(!t.request||t.deletedUser))return null;
    matched+=Number(user)+Number(assistant);
    if(!t.reply&&!t.deletedAssistant)return null;
    if((user||t.deletedUser)&&(assistant||t.deletedAssistant))continue;
    const revised:ChatTurn={...t};
    if(user){revised.request='';revised.deletedUser=true;}
    if(assistant){
      revised.reply='';revised.deletedAssistant=true;
      delete revised.sources;delete revised.usage;delete revised.metrics;delete revised.contextUsageSource;
    }
    retained.add(t.id);
    turns.push(revised);
  }
  if(matched!==selected.length)return null;
  let checkpoint:LegacyContextCheckpoint|null|undefined;
  try{checkpoint=reviseCheckpoint(c,ids,retained);}catch(_){return null;}
  return checkpoint===null?null:{turns,...(checkpoint?{checkpoint}:{})};
}
