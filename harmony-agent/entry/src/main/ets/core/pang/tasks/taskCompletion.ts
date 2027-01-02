// Ported from ui/components/TaskCompletionCard.kt and AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {MessageRow} from '../../foundation/controller';
import type {ToolActivityMessageUi} from '../../eta/model/conversation';

export interface TaskCompletion {
  turn:string;outcome:'success'|'stopped'|'failed';headline:string;failure:string;
  elapsedMs?:number;tokens?:number;tools:string[];failed:number;
}
export function completionHeadline(text:string):string{
  const line=text.split(/\r?\n/).map(s=>s.trim().replace(/^[#> ]+/,'').trim()).find(Boolean)||'';
  if(line.startsWith('```')||line.startsWith('~~~')||line.startsWith('|'))return '';
  return line.split('。')[0].split('. ')[0].replace(/\*\*|`/g,'').trim();
}
export function completionFor(row:MessageRow,steps?:ToolActivityMessageUi[]):TaskCompletion|undefined{
  if(!steps?.length||row.active||row.deletedAssistant||!row.resultStatus||row.resultStatus==='running')return;
  const outcome=row.resultStatus==='stopped'?'stopped':
    row.resultStatus==='completed'&&row.reply?'success':'failed';
  // A stopped turn is not a failed tool. Its reply remains in the message
  // list and the card uses the localized status instead of copying its body.
  const answer=outcome==='stopped'?'':outcome==='success'?row.reply:row.notice||row.reply;
  const input=row.usage?.inputTokens,output=row.usage?.outputTokens;
  return {turn:row.id,outcome,headline:completionHeadline(answer),failure:outcome==='success'?'':answer,
    elapsedMs:row.elapsedMs??undefined,tokens:input!=null&&output!=null?input+output:undefined,
    tools:steps.map(step=>step.toolName),failed:steps.filter(step=>step.status==='Failed').length};
}
