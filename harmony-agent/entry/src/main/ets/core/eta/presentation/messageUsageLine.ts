// PANG turn-stat placement adapted from ChatStatsPopover.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony has measured input/output counters, not decode speed or first-token timings.
import { TokenUsageUi } from '../model/conversation';

export interface KnownMessageUsageCounts { input:number|null; output:number|null; }
function knownCounter(value:number|null|undefined):number|null{
  return typeof value==='number'&&Number.isSafeInteger(value)&&value>=0?value:null;
}
export function knownMessageUsageCounts(usage:TokenUsageUi|null):KnownMessageUsageCounts{
  return {input:knownCounter(usage?.inputTokens),output:knownCounter(usage?.outputTokens)};
}
/** A local display choice only; never changes stored usage or invents counters. */
export function displayedMessageUsageCounts(usage:TokenUsageUi|null,showTurnStats:boolean):KnownMessageUsageCounts{
  return showTurnStats?knownMessageUsageCounts(usage):{input:null,output:null};
}
export function messageUsageLine(usage:TokenUsageUi|null, tokensLabel:string, inputLabel:string, outputLabel:string):string {
  const parts:string[]=[];
  const {input,output}=knownMessageUsageCounts(usage);
  if(input!==null)parts.push(inputLabel+' '+String(input));
  if(output!==null)parts.push(outputLabel+' '+String(output));
  return parts.length?tokensLabel+' · '+parts.join(' · '):'';
}
