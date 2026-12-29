export interface TokenUsage {input:number;output:number;total:number;decodeMs?:number;decodeTokens?:number;
  stepCount?:number;llmMs?:number;ttftMs?:number;ttftSteps?:number;cachedTokens?:number;cacheWriteTokens?:number;promptTokens?:number;reasoningTokens?:number;
}
function optionalCounts(value:Partial<TokenUsage>):Partial<TokenUsage>{
  const result:Partial<TokenUsage>={};
  if(Number.isSafeInteger(value.stepCount)&&Number(value.stepCount)>0)result.stepCount=value.stepCount;
  if(Number.isSafeInteger(value.llmMs)&&Number(value.llmMs)>0)result.llmMs=value.llmMs;
  if(Number.isSafeInteger(value.ttftMs)&&Number(value.ttftMs)>0){
    result.ttftMs=value.ttftMs;
    result.ttftSteps=Number.isSafeInteger(value.ttftSteps)&&Number(value.ttftSteps)>0?value.ttftSteps:1;
  }
  if(Number.isSafeInteger(value.cachedTokens)&&Number(value.cachedTokens)>=0)result.cachedTokens=value.cachedTokens;
  if(Number.isSafeInteger(value.cacheWriteTokens)&&Number(value.cacheWriteTokens)>=0)result.cacheWriteTokens=value.cacheWriteTokens;
  if(Number.isSafeInteger(value.promptTokens)&&Number(value.promptTokens)>=0)result.promptTokens=value.promptTokens;
  if(Number.isSafeInteger(value.reasoningTokens)&&Number(value.reasoningTokens)>=0)result.reasoningTokens=value.reasoningTokens;
  return result;
}
function addCount(a:number|undefined,b:number|undefined):number|undefined{
  return a===undefined&&b===undefined?undefined:(a||0)+(b||0);
}
function measured(ms:unknown,tokens:unknown):Pick<TokenUsage,'decodeMs'|'decodeTokens'>{
 if(typeof ms!=='number'||!Number.isSafeInteger(ms)||ms<=0||typeof tokens!=='number'||!Number.isSafeInteger(tokens)||tokens<=0)return {};
 return {decodeMs:ms,decodeTokens:tokens};
}
export function usageOf(value:any):TokenUsage|undefined{
 if(!value)return undefined;const input=value.input_tokens??value.prompt_tokens??value.promptTokenCount??value.input,output=value.output_tokens??value.completion_tokens??value.candidatesTokenCount??value.output;
 if(typeof input!=='number'||typeof output!=='number'||!Number.isSafeInteger(input)||!Number.isSafeInteger(output)||input<0||output<0)return undefined;
 const total=value.total_tokens??value.totalTokenCount??value.total??input+output;return {...optionalCounts(value),...measured(value.decodeMs,value.decodeTokens??output),input,output,total:typeof total==='number'&&Number.isSafeInteger(total)&&total>=0?total:input+output};
}
export function sumUsage(a:TokenUsage|undefined,b:TokenUsage):TokenUsage{
 const first=measured(a?.decodeMs,a?.decodeTokens??a?.output),next=measured(b.decodeMs,b.decodeTokens??b.output);
 const summed=optionalCounts({stepCount:a?(a.stepCount||1)+(b.stepCount||1):b.stepCount,
   llmMs:addCount(a?.llmMs,b.llmMs),ttftMs:addCount(a?.ttftMs,b.ttftMs),ttftSteps:addCount(a?.ttftSteps,b.ttftSteps),
   cacheWriteTokens:addCount(a?.cacheWriteTokens,b.cacheWriteTokens),
   promptTokens:a?.promptTokens===undefined&&b.promptTokens===undefined?undefined:(a?.promptTokens??a?.input??0)+(b.promptTokens??b.input),
   cachedTokens:addCount(a?.cachedTokens,b.cachedTokens),reasoningTokens:addCount(a?.reasoningTokens,b.reasoningTokens)});
 return {...summed,...measured((first.decodeMs||0)+(next.decodeMs||0),(first.decodeTokens||0)+(next.decodeTokens||0)),input:(a?.input||0)+b.input,output:(a?.output||0)+b.output,total:(a?.total||0)+b.total};}

/** Keep the durable token tuple compatible with usage reports. Model timing
 * and cache counters belong to the same turn, but are optional diagnostics. */
export type TurnMetrics=Omit<TokenUsage,'input'|'output'|'total'>;
interface UsageRow {usage?:TokenUsage;metrics?:TurnMetrics}
export function detailedUsage(row:UsageRow):TokenUsage|undefined{
  return row.usage?{...row.metrics,...row.usage}:undefined;
}
export function usageRow(raw:unknown,counters?:unknown):UsageRow{
  const usage=usageOf(raw);
  if(!usage)return {};
  const extra=counters&&typeof counters==='object'?counters as TurnMetrics:{};
  const combined={...extra,...usage};
  const metrics:TurnMetrics={...optionalCounts(combined),...measured(combined.decodeMs,combined.decodeTokens??usage.output)};
  return {usage:{input:usage.input,output:usage.output,total:usage.total},
    ...(Object.keys(metrics).length?{metrics}:{})};
}
