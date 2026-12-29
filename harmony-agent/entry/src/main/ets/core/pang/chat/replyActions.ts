// Ported from ui/app/RoleplayConversationReducer.kt, agent/model/GiveUpHeuristic.kt,
// ui/components/RecheckAction.kt and data/repository/ConversationBranchBoundary.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatTurn,Conversation } from '../../conversations';
import type { RoleplayReplyRevision } from '../../eta/model/runtimeProjection';

function words(text:string):string[]{return text.split('|');}
const gaveUp=words("做不到|无法完成|无法实现|无法解决|没能|没有成功|未能|未成功|失败|报错|出错|行不通|不可行|无能为力|搞不定|無法完成|無法實現|無法解決|沒能|沒有成功|失敗|報錯|出錯|cannot|can't|unable to|failed|couldn't");
const solved=words("已修复|已解决|修好了|已经修复|已经解决|全部通过|已通过|都通过|已成功|成功了|搞定了|已修復|已解決|修好|全部通過|已通過|fixed|resolved|all tests pass|now works|succeeded");
export function looksLikeGaveUp(text:string):boolean{
  const tail=text.slice(-600).toLowerCase(),ending=tail.slice(-200);
  return gaveUp.some(term=>tail.includes(term))&&!solved.some(term=>ending.includes(term));
}
export function canRecheck(chat:Conversation|undefined,message:string):boolean{
  if(!chat||chat.turns.some(t=>t.status==='running'))return false;
  for(let i=chat.turns.length-1;i>=0;i--){
    const turn=chat.turns[i];
    if(turn.deletedAssistant||!turn.reply.trim())continue;
    const last=turn.steps[turn.steps.length-1];
    return !!last&&turn.id+'-assistant'===message&&(last.status==='failed'||looksLikeGaveUp(turn.reply));
  }
  return false;
}
export function readRevision(raw:unknown,current:string):RoleplayReplyRevision{
  const value=raw as RoleplayReplyRevision;
  if(!value||typeof value.original!=='string'||!Array.isArray(value.candidates)||!value.candidates.length||
    !value.candidates.every((v:string)=>typeof v==='string')||!Number.isSafeInteger(value.selected)||
    value.selected<0||value.selected>=value.candidates.length||value.candidates[value.selected]!==current)
    throw Error('角色消息候选无效');
  return {original:value.original,candidates:value.candidates.slice(),selected:value.selected};
}
export function addRevision(before:RoleplayReplyRevision|undefined,original:string,content:string):RoleplayReplyRevision{
  const source=before||{original,candidates:[original],selected:0};
  return {original:source.original,candidates:source.candidates.concat(content),selected:source.candidates.length};
}
export function applyStoryReply(turn:ChatTurn,content:string):void{
  turn.replyCandidates=addRevision(turn.replyCandidates,turn.reply,content);
  turn.reply=content;
  delete turn.rewriteInterrupted;
}
export function branchPoint(chat:Conversation,messageId:string):number{
  if(!chat.id||chat.id.startsWith('archive-')||chat.mode!=='chat'||chat.turns.some(t=>t.status==='running'))return -1;
  const end=chat.turns.findIndex(t=>t.id+'-assistant'===messageId);
  if(end<0)return -1;
  const last=chat.turns[end];
  if(last.status!=='completed'||last.deletedAssistant||!last.reply.trim()||last.notice)return -1;
  for(let i=0;i<=end;i++){
    const turn=chat.turns[i];
    if(turn.mode!=='chat'||turn.steps.some(s=>s.status==='running'||s.status==='interrupted'))return -1;
  }
  const cp=chat.modelCheckpoint;
  // A compacted snapshot can include turns after the requested fork. Never
  // let the next model request inherit such a summary or replay its tools.
  return cp&&cp.sourceTurnIds.some((id,i)=>i>end||chat.turns[i]?.id!==id)?-1:end;
}
