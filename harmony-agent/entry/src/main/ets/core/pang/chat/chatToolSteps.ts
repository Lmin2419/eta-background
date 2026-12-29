// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentRunMessageProjector.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Conversation, StepStatus } from '../../conversations';
import { ToolActivityMessageUi, ToolActivityStatusUi, toolActivityMessage } from '../../eta/model/conversation';
import { recordedLocalTimeSteps } from './recordedLocalTimeSteps';

import { chatStepName } from '../../toolSummary';

const statuses:Record<StepStatus,ToolActivityStatusUi> = {
  running:'Running', completed:'Success', failed:'Failed', interrupted:'Unknown'
};

/** Old journals have opaque detail, often with no way to separate inputs and results.
 * Only show the split summaries written by the ordinary chat runtime. */
export function chatToolSteps(chat:Conversation|undefined,history:Conversation|undefined=chat):Map<string,ToolActivityMessageUi[]> {
  const result=recordedLocalTimeSteps(history);
  if (chat?.mode!=='chat') return result;
  for (const turn of chat.turns) {
    if (turn.mode!=='chat') continue;
    const cards:ToolActivityMessageUi[]=[];
    for (const step of turn.steps) {
      const name=chatStepName(step.tool), split=step.argsLength, detail=step.detail||'';
      if (!name || split===undefined || split>detail.length || (step.status==='running' && turn.status!=='running')) continue;
      const status=statuses[step.status];
      const summary=detail.slice(split ? split+1 : 0);
      const card=toolActivityMessage(turn.id+'-tool-0-'+step.id,name,status,detail.slice(0,split),null,summary||null);
      if(name.startsWith('file_')&&status==='Success'&&/^step_\d+_\d+$/.test(step.id))
        card.workspace={owner:chat.id,turn:turn.id,step:step.id};
      cards.push(card);
    }
    if (cards.length) result.set(turn.id,cards);
  }
  return result;
}
