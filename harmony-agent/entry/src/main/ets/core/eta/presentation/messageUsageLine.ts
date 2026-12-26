// PANG turn-stat placement adapted from ChatStatsPopover.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony has measured input/output counters, not decode speed or first-token timings.
import { TokenUsageUi } from '../model/conversation';

export function messageUsageLine(usage:TokenUsageUi|null, tokensLabel:string, inputLabel:string, outputLabel:string):string {
  const parts:string[]=[];
  const input=usage?.inputTokens;
  const output=usage?.outputTokens;
  if(input!==null&&input!==undefined&&Number.isSafeInteger(input)&&input>=0)parts.push(inputLabel+' '+String(input));
  if(output!==null&&output!==undefined&&Number.isSafeInteger(output)&&output>=0)parts.push(outputLabel+' '+String(output));
  return parts.length?tokensLabel+' · '+parts.join(' · '):'';
}
