// Local ordinary-chat projection aligned with TurnProcessRow in AgentWorkProcess.kt
// at bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentChatMessageUi } from '../../eta/model/conversation';

/** Waiting placeholders and streaming chunks do not constitute recorded steps.
 * Only real received nonempty thinking records count; one record may contain many
 * chunks. Do not infer tool work or duration from text size or message count. */
export function recordedThinkingCount(messages:AgentChatMessageUi[]):number {
  const unique=new Set<string>();
  for(const message of messages){
    if(message.kind==='thinking'&&message.id.length>0&&message.content.trim().length>0)unique.add(message.id);
  }
  return unique.size;
}
