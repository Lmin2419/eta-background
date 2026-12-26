// PANG turn-stat placement adapted from ChatStatsPopover.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony has measured input/output counters, not decode speed or first-token timings.
import { TokenUsageUi } from '../model/conversation';

export interface MessageUsageCounts { input:string|null; output:string|null; }
function measuredCount(value:number|null|undefined):string|null {
  return value!==null&&value!==undefined&&Number.isSafeInteger(value)&&value>=0?String(value):null;
}
export function messageUsageCounts(usage:TokenUsageUi|null):MessageUsageCounts {
  return {input:measuredCount(usage?.inputTokens),output:measuredCount(usage?.outputTokens)};
}

export function messageUsageLine(usage:TokenUsageUi|null, tokensLabel:string, inputLabel:string, outputLabel:string):string {
  const parts:string[]=[];
  const counts=messageUsageCounts(usage);
  if(counts.input!==null)parts.push(inputLabel+' '+counts.input);
  if(counts.output!==null)parts.push(outputLabel+' '+counts.output);
  return parts.length?tokensLabel+' · '+parts.join(' · '):'';
}
