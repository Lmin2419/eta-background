import { retrySeries } from '../pang/chat/retryCountdown';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatBody.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { waitingMarker } from '../pang/chat/network';
import { displayStopNotice } from '../pang/chat/stoppedNoticePresentation';
import { completionFor } from '../pang/tasks/taskCompletion';
import { MessageRow } from '../foundation/controller';
import { AgentChatMessageUi, ToolActivityMessageUi, agentMessage, thinkingMessage, userMessage, noticeMessage } from './model/conversation';
/** Durable 0.9 turn schema to Eta's message identities. Never infer or execute tools. */
export function foundationChatMessages(rows:MessageRow[],previous:AgentChatMessageUi[]=[],toolSteps?:ReadonlyMap<string,ToolActivityMessageUi[]>):AgentChatMessageUi[] {
  const old=new Map(previous.map(m=>[m.id,m]));
  const result:AgentChatMessageUi[]=[];
  function add(value:AgentChatMessageUi):void {const before=old.get(value.id);result.push(before&&JSON.stringify(before)===JSON.stringify(value)?before:value);}
  for(const row of rows){
    const user=userMessage(row.id+'-user',row.request);
    if(row.references)user.references=row.references;
    if(row.attachments?.length)user.attachments=row.attachments;
    if(!row.deletedUser)add(user);
    if(row.waitingNetwork){add(noticeMessage(waitingMarker(row.id),'Marker'));continue;}
    for(const item of row.supplements||[])add(userMessage(row.id+'-supplement-'+item.id,item.text));
    if(row.reasoning?.trim()||(row.active&&!row.reply&&!toolSteps?.has(row.id)))add({...thinkingMessage(row.id+'-thinking',row.reasoning,row.active&&!row.reply),elapsedSeconds:row.reasoningSeconds??null});
    // Optional display-only metadata; all execution/queue projections continue using the default empty map.
    for(const step of toolSteps?.get(row.id)||[])add({...step});
    // Keep the verified warning available when the process preceding a final answer folds.
    if(row.reviewFailures)add({...noticeMessage('assistant-'+row.id+'-review-1','Marker'),
      reviewFailures:row.reviewFailures,keepVisible:true});
    if(!row.active)for(const group of retrySeries(row.retryRounds)){
      add({...noticeMessage('assistant-'+row.id+'-retry-'+group.first,'ModelRetry'),retryProgress:group.attempt+'/'+group.max});
    }
    const completion=completionFor(row,toolSteps?.get(row.id));
    const card=completion?{completion}:{};
    const hasNotice=!!row.notice || (row.resultStatus==='stopped'&&!row.active&&!row.deletedAssistant);
    if(!row.deletedAssistant&&row.reply)add({...(completion?.outcome==='success'||!hasNotice?card:{}),...agentMessage(row.id+'-assistant',row.reply,row.active),
      ...(row.roleReply?{characterEditable:true,candidateCount:row.candidateCount||1,selectedCandidate:row.selectedCandidate||0,rewriteInterrupted:row.rewriteInterrupted}:{}),
      ...(row.recheck?{recheck:true}:{}),
      ...(row.savingsModelName?{savingsModelName:row.savingsModelName,savingsDefaultModelId:row.savingsDefaultModelId}:{}),...(row.deletedUser?{unpaired:true}:{}),usage:row.usage||null,...(row.elapsedMs!=null?{elapsedMs:row.elapsedMs,performance:row.performance,decodeMs:row.decodeMs,decodeTokens:row.decodeTokens}:{})});
    if(hasNotice){
      const notice=noticeMessage(row.id+'-notice',row.resultStatus==='stopped'?'Stopped':row.resultStatus==='interrupted'?'Interrupted':'RuntimeFailed',row.notice||null);
      add({...(completion?.outcome==='success'?{}:card),...displayStopNotice(notice)});
    }
    else if(!row.active&&!row.reply&&!row.deletedAssistant)add({...noticeMessage(row.id+'-notice','EmptyResult'),...card});
  }
  return result;
}
