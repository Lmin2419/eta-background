// Read-only projection into the existing Android AgentWorkProcess presentation @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Ordinary, already-retained local time-read metadata only. No dispatch, arguments, results or system reads.
import { CHAT_LIMITS } from '../../conversations';
import type { Conversation,ChatStep } from '../../conversations';
import { ToolActivityMessageUi,ToolActivityStatusUi,toolActivityMessage } from '../../eta/model/conversation';
function displayedStatus(step:ChatStep):ToolActivityStatusUi|null{
  switch(step.status){case 'running':return 'Running';case 'completed':return 'Success';case 'failed':return 'Failed';case 'interrupted':return 'Unknown';default:return null;}
}
/** Fail closed for the entire retained history, rather than displaying a safe-looking subset of a mixed run. */
export function recordedLocalTimeSteps(conversation:Conversation|null|undefined):Map<string,ToolActivityMessageUi[]>{
  const none=new Map<string,ToolActivityMessageUi[]>();
  if(!conversation||conversation.mode!=='chat'||conversation.projectId!==undefined||conversation.modelCheckpoint!==undefined||!Array.isArray(conversation.turns)||conversation.turns.length>CHAT_LIMITS.turns)return none;
  const result=new Map<string,ToolActivityMessageUi[]>(),turnIds=new Set<string>();
  for(const turn of conversation.turns){
    if(!turn||typeof turn.id!=='string'||!turn.id||turnIds.has(turn.id)||turn.mode!=='chat'||
      (turn.attachments!==undefined&&(!Array.isArray(turn.attachments)||turn.attachments.length!==0))||
      (turn.contextNote!==undefined&&turn.contextNote!=='')||
      (turn.revisionOf!==undefined&&turn.revisionOf!=='')||
      !['running','completed','stopped','failed','interrupted'].includes(turn.status)||!Array.isArray(turn.steps)||turn.steps.length>CHAT_LIMITS.steps)return none;
    turnIds.add(turn.id);const seen=new Set<string>(),rows:ToolActivityMessageUi[]=[];
    for(const step of turn.steps){
      if(!step||step.tool!=='time_now'||typeof step.id!=='string'||!step.id||seen.has(step.id))return none;
      const status=displayedStatus(step);if(status===null||(status==='Running'&&turn.status!=='running'))return none;
      seen.add(step.id);
      rows.push(toolActivityMessage('local-time-step:'+JSON.stringify([turn.id,rows.length]),'time_now',status));
    }
    if(rows.length)result.set(turn.id,rows);
  }
  return result;
}
