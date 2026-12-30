// Ported from ui/components/ChatStatsPopover.kt, ui/model/SessionStatsProjection.kt
// and ui/model/CacheUsageDiagnostics.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { detailedUsage } from '../../usage';
import type { ChatTurn,Conversation } from '../../conversations';
import type { CompactionCosts } from '../../eta/model/conversation';
import type { ChildUsageTotals } from '../tools/subagents';
import { decodeContextSnapshot } from '../../eta/context/agentContextSession';

export interface TurnPerformance {
  steps:number;llmMs:number;toolMs:number;ttftMs:number;ttftSteps:number;decodeMs:number;decodeTokens:number;
}
export interface SessionPerformance extends TurnPerformance {
  turns:number;prompt:number;output:number;reasoning:number;cached:number;written:number;misses:number;total:number;
  children:ChildUsageTotals;compaction?:CompactionCosts;payback?:number;turnsAfter:number;
}
export function emptyPerformance():TurnPerformance{
  return {steps:0,llmMs:0,toolMs:0,ttftMs:0,ttftSteps:0,decodeMs:0,decodeTokens:0};
}
export function emptySessionPerformance():SessionPerformance{
  return {...emptyPerformance(),turns:0,prompt:0,output:0,reasoning:0,cached:0,written:0,misses:0,total:0,
    children:{count:0,input:0,cached:0,output:0},turnsAfter:0};
}
function positive(value?:number):number{
  return value&&Number.isSafeInteger(value)&&value>0?value:0;
}
export function turnPerformance(turn:ChatTurn):TurnPerformance|undefined{
  if(turn.status==='running'||turn.status==='interrupted'||turn.deletedAssistant)return undefined;
  const usage=detailedUsage(turn);
  let toolMs=0;
  for(const step of turn.steps){
    if(step.endedAt!==undefined)toolMs+=positive(step.endedAt-step.startedAt);
  }
  const llmMs=positive(usage?.llmMs),ttftMs=positive(usage?.ttftMs);
  const decodeMs=positive(usage?.decodeMs),decodeTokens=positive(usage?.decodeTokens??usage?.output);
  if(!llmMs&&!toolMs&&!ttftMs&&!(decodeMs&&decodeTokens))return undefined;
  return {llmMs,toolMs,steps:positive(usage?.stepCount)||1,ttftMs,ttftSteps:ttftMs?positive(usage?.ttftSteps)||1:0,
    decodeMs:decodeTokens?decodeMs:0,decodeTokens:decodeMs?decodeTokens:0};
}
export function averageFirstToken(s:TurnPerformance):number{
  return s.ttftSteps>0?Math.floor(s.ttftMs/s.ttftSteps):0;
}
export function outputRate(s:TurnPerformance):string{
  if(!s.decodeMs||!s.decodeTokens)return '';
  const tps=s.decodeTokens*1000/s.decodeMs;
  return (tps>=10?Math.round(tps):Math.round(tps*10)/10)+' tok/s';
}
export function shortDuration(ms:number):string{
  const value=Math.max(ms,0);
  if(value<10000)return (Math.round(value/100)/10).toFixed(1)+'s';
  const seconds=Math.round(value/1000);
  return seconds<60?seconds+'s':Math.floor(seconds/60)+'m '+seconds%60+'s';
}
export function hitPercent(cached:number,total:number):string{
  if(total<=0||cached<0)return '';
  if(cached>=total)return '100';
  const ratio=cached/total*100;
  if(Math.round(ratio)<100)return String(Math.round(ratio));
  return Math.min(Math.floor(ratio*10)/10,99.9).toFixed(1);
}
export function sessionPerformance(chat?:Conversation,children?:ChildUsageTotals):SessionPerformance{
  const result=emptySessionPerformance();
  if(!chat)return result;
  const checkpoint=chat.modelCheckpoint,snapshot=decodeContextSnapshot(checkpoint?.snapshot),summary=snapshot?.compactionStats;
  const folded=checkpoint?.sourceTurnIds.length??0;
  const costs=summary?.costs;
  result.compaction=costs;
  if(children)result.children=children;
  let previous:number|undefined,postSize:number|undefined,rebuild=0;
  for(let i=0;i<chat.turns.length;i++){
    const turn=chat.turns[i],u=detailedUsage(turn);
    if(turn.deletedAssistant||turn.status==='interrupted'||turn.status==='running')continue;
    const perf=turnPerformance(turn);
    if(!u&&!perf)continue;
    const steps=positive(u?.stepCount)||1;
    result.turns++;result.steps+=steps;
    if(perf){
      result.llmMs+=perf.llmMs;result.toolMs+=perf.toolMs;
      result.ttftMs+=perf.ttftMs;result.ttftSteps+=perf.ttftSteps;
      result.decodeMs+=perf.decodeMs;result.decodeTokens+=perf.decodeTokens;
    }
    if(!u)continue;
    const prompt=u.promptTokens??u.input;
    const cached=Math.min(prompt,positive(u.cachedTokens)),missed=prompt-cached;
    result.written+=Math.min(missed,positive(u.cacheWriteTokens));
    result.prompt+=prompt;result.output+=u.output;result.cached+=cached;result.reasoning+=positive(u.reasoningTokens);
    const stepEnd=steps===1?prompt:Math.floor(Math.max(0,prompt-u.output)/steps);
    if(costs&&i>=folded&&result.turnsAfter++===0){
      const growth=steps===1?Math.max(0,prompt-Math.max(previous||0,summary?.tokensBefore||0)):0;
      rebuild=Math.max(0,missed-growth);postSize=stepEnd||undefined;
    }else if(previous!==undefined&&u.cachedTokens!==undefined){
      if(steps===1)result.misses+=Math.max(0,missed-Math.max(0,prompt-previous));
      else if(!cached&&previous>=1024)result.misses+=Math.min(missed,previous);
    }
    previous=stepEnd;
  }
  if(costs){
    const before=summary?.tokensBefore??costs.prompt,output=summary?.summaryTokens??0;
    const after=postSize??output;
    const repay=Math.max(0,costs.prompt-costs.cached)+rebuild;
    const once=Math.max(0,0.9*repay+4*output-0.1*before);
    if(before>after)result.payback=Math.ceil(once/((before-after)*0.1));
  }
  result.total=result.prompt+result.output+(costs?.total||0)+result.children.input+result.children.output;
  return result;
}
