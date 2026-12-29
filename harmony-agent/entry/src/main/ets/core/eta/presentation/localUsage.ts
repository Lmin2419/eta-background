// PANG usage UI adapted from ui/screens/usage/UsageScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Merge retained turns with locally measured run totals, never estimate a price.
import type { ConversationDocument } from '../../conversations';
import type { UsageEntry } from '../../pang/model/usageLedger';
import { detailedUsage,TokenUsage } from '../../usage';

export interface LocalUsageTotals {
  input: number | null; output: number | null; total: number | null;
  knownTurns: number; unknownTurns: number; cached?: number;
}
export interface LocalUsageDay { key: string; month: number; day: number; totals: LocalUsageTotals }
export interface LocalUsageModel { label: string | null; totals: LocalUsageTotals }
export interface LocalUsageSummary { today: LocalUsageTotals; days: LocalUsageDay[]; models: LocalUsageModel[] }
interface Accumulator { cached?:number; input: number; output: number; total: number; knownTurns: number; unknownTurns: number }
function blank(): Accumulator { return {input:0,output:0,total:0,knownTurns:0,unknownTurns:0}; }
function valid(value: TokenUsage | undefined): value is TokenUsage {
  return !!value && [value.input,value.output,value.total].every(n => Number.isSafeInteger(n) && n >= 0);
}
function add(acc: Accumulator, value: TokenUsage | undefined): void {
  if (!valid(value)) { acc.unknownTurns++;return; }
  if(value.cachedTokens!==undefined)acc.cached=(acc.cached??0)+Math.min(value.cachedTokens,value.input);
  acc.knownTurns++;acc.input+=value.input;acc.output+=value.output;acc.total+=value.total;
}
function exact(value:number,count:number):number|null {return count>0&&Number.isSafeInteger(value)?value:null;}
function finish(acc:Accumulator):LocalUsageTotals {
  return {...(acc.cached===undefined?{}:{cached:acc.cached}),knownTurns:acc.knownTurns,unknownTurns:acc.unknownTurns,
    input:exact(acc.input,acc.knownTurns),output:exact(acc.output,acc.knownTurns),total:exact(acc.total,acc.knownTurns)};
}
function dayKey(date:Date):string {
  return date.getFullYear()+'-'+String(date.getMonth()+1).padStart(2,'0')+'-'+String(date.getDate()).padStart(2,'0');
}

/** Group by the recorded request start date in the current local calendar.
 * Persisted figures can be partial, especially for interrupted/running turns.
 * Missing values remain unknown; never estimate usage from message length. */
export function localUsageSummary(document:ConversationDocument,now:number,entries:readonly UsageEntry[]=[]):LocalUsageSummary {
  const today=new Date(now);
  if(!Number.isFinite(today.getTime()))throw Error('Invalid local summary date');
  const days:LocalUsageDay[]=[];const buckets=new Map<string,Accumulator>();
  for(let offset=6;offset>=0;offset--){
    const date=new Date(today.getFullYear(),today.getMonth(),today.getDate()-offset);
    const key=dayKey(date);const acc=blank();buckets.set(key,acc);
    days.push({key,month:date.getMonth()+1,day:date.getDate(),totals:finish(acc)});
  }
  const models=new Map<string|null,Accumulator>();
  const counted=new Set<string>();
  function include(time:number,name:string,usage?:TokenUsage){
    const date=new Date(time);if(!Number.isFinite(date.getTime())||time>now)return;
    const daily=buckets.get(dayKey(date));if(!daily)return;
    add(daily,usage);
    const label=name.trim()||null;
    let model=models.get(label);if(!model){model=blank();models.set(label,model);}
    add(model,usage);
  }
  for(const entry of entries){
    if(counted.has(entry.id))continue;
    include(entry.time,entry.model,entry.usage);
    counted.add(entry.id);
  }
  for(const conversation of document.conversations){
    for(const turn of conversation.turns){
      if(turn.copiedTurn||turn.waitingNetwork)continue;
      if(!counted.has(turn.id))include(turn.startedAt,turn.modelLabel,detailedUsage(turn));
    }
  }
  for(const day of days)day.totals=finish(buckets.get(day.key)!);
  const grouped:Array<LocalUsageModel>=Array.from(models.entries()).map(([label,acc])=>({label,totals:finish(acc)}));
  grouped.sort((a,b)=>(b.totals.total??-1)-(a.totals.total??-1) || (a.label??'').localeCompare(b.label??''));
  return {today:days[days.length-1].totals,days,models:grouped};
}
export function localUsageBarFraction(total:number|null,days:readonly LocalUsageDay[]):number {
  const max=days.reduce((value,day)=>Math.max(value,day.totals.total??0),0);
  return total===null||max<=0?0:Math.min(1,Math.max(0,total/max));
}

/** Preserve a platform-localized count when available. An unavailable formatter
 * (including preview platform shims) must never turn a measured number into an
 * empty label; the fallback is the same exact integer, not an estimate. */
export function formatLocalUsageCount(total:number|null,localized:(count:number)=>string):string|null {
  if(total===null||!Number.isSafeInteger(total)||total<0)return null;
  try{
    const formatted=localized(total);
    if(typeof formatted==='string'&&formatted.trim().length>0)return formatted;
  }catch(_){}
  return String(total);
}
