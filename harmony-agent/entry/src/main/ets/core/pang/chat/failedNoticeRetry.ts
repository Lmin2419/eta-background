import type { Conversation } from '../../conversations';
import type { AgentChatMessageUi } from '../../eta/model/conversation';

/** Presentation eligibility only: never sends or changes a conversation. */
export interface FailedNoticeRetryGate {
  ready:boolean; busy:boolean; active:boolean; editing:boolean; mutationPending:boolean;
  visible:boolean; actionsEnabled:boolean;
}
export interface FailedNoticeRetryRow {
  id:string; resultStatus?:string; active:boolean; reply:string; notice:string;
}
export function failedNoticeRetryAllowed(gate:FailedNoticeRetryGate):boolean {
  return gate.ready&&!gate.busy&&!gate.active&&!gate.editing&&!gate.mutationPending&&gate.visible&&gate.actionsEnabled;
}
export function failedNoticeRetryEligible(expectedConversationId:string,selectedConversationId:string,allowed:boolean,
  noticeId:string,row:FailedNoticeRetryRow|undefined,message:AgentChatMessageUi|undefined):boolean {
  return allowed&&expectedConversationId.length>0&&expectedConversationId===selectedConversationId&&
    !!row&&row.id.length>0&&row.resultStatus==='failed'&&row.active===false&&row.reply===''&&row.notice.trim().length>0&&
    noticeId===row.id+'-notice'&&message?.kind==='notice'&&message.id===noticeId&&message.code==='RuntimeFailed'&&message.running===false;
}

/** A mixed or unproven selected history must never acquire the new Retry action.
 * Read the metadata already in the selected conversation; do not expose it to UI.
 */
export function ordinaryFailedRetryHistory(conversation:Conversation|undefined,selectedId:string):boolean {
  return !!conversation&&selectedId.length>0&&conversation.id===selectedId&&conversation.mode==='chat'&&
    Array.isArray(conversation.turns)&&conversation.turns.every(turn=>!!turn&&turn.mode==='chat'&&
      Array.isArray(turn.steps)&&turn.steps.length===0&&
      (turn.attachments===undefined||(Array.isArray(turn.attachments)&&turn.attachments.length===0))&&
      (turn.contextNote===undefined||turn.contextNote===''));
}
/** Only exact notice IDs cross the view boundary. The click must independently recheck. */
export function ordinaryFailedRetryNoticeIds(conversation:Conversation|undefined,selectedId:string,
  rows:FailedNoticeRetryRow[],messages:AgentChatMessageUi[]):string[] {
  if(!ordinaryFailedRetryHistory(conversation,selectedId)||!conversation)return [];
  return conversation.turns.filter(turn=>turn.status==='failed'&&turn.reply===''&&typeof turn.request==='string'&&
    turn.request.trim().length>0&&typeof turn.notice==='string'&&turn.notice.trim().length>0).map(turn=>turn.id+'-notice').filter(id=>{
      const matchingRows=rows.filter(row=>row.id+'-notice'===id),matchingMessages=messages.filter(message=>message.id===id);
      return matchingRows.length===1&&matchingMessages.length===1&&
        failedNoticeRetryEligible(selectedId,selectedId,true,id,matchingRows[0],matchingMessages[0]);
    });
}
