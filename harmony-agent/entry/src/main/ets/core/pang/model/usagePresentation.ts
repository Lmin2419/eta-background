// Ported WeekChart presentation from app/src/main/kotlin/io/github/mangi/eta/ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LocalUsageDay, LocalUsageSummary, localUsageBarFraction } from '../../eta/presentation/localUsage';
import { renderKey } from '../../eta/renderKey';

export interface UsageChartEntry {
  day:LocalUsageDay;
  amount:number|null;
  fraction:number|null;
  unknown:boolean;
}
/** Keep unknown separate from real zero in both the chart and accessible table. */
export function usageChartEntries(summary:LocalUsageSummary):UsageChartEntry[]{
  return summary.days.map(day=>({
    day,amount:day.totals.total,
    fraction:day.totals.total===null?null:localUsageBarFraction(day.totals.total,summary.days),
    unknown:day.totals.total===null
  }));
}
/** One actual selected entry supplies both the displayed date/value and its counters. */
export function selectedUsageEntries(summary:LocalUsageSummary,index:number):UsageChartEntry[]{
  const entries=usageChartEntries(summary);
  return Number.isInteger(index)&&index>=0&&index<entries.length?[entries[index]]:[];
}
/** Date plus recorded aggregates only; recreate a captured summary if either changes. */
export function selectedUsageEntryKey(entry:UsageChartEntry):string{
  return renderKey('usage-selected:'+entry.day.key,entry.day.totals);
}
export function hasUsageHistory(summary:LocalUsageSummary):boolean {
  return summary.days.some(day=>day.totals.knownTurns>0||day.totals.unknownTurns>0)||summary.models.length>0;
}

/** Android UsageLedger.kt formatTokens @ bc970716. Compact display only:
 * the actual safe integer remains in the summary and in accessibility text.
 * Unknown is null, not 0 or an estimated count. Round exactly one decimal
 * using integer quotient/remainder instead of multiplying large counts.
 */
export function compactUsageCount(value:number|null,language:string):string|null{
  if(value===null||!Number.isSafeInteger(value)||value<0)return null;
  const chinese=/^zh(?:[-_]|$)/i.test(language);
  let unit=1,suffix='';
  if(chinese&&value>=10000){unit=10000;suffix=' 万';}
  else if(!chinese&&value>=1000000){unit=1000000;suffix='M';}
  else if(!chinese&&value>=1000){unit=1000;suffix='K';}
  if(unit===1)return String(value);
  const whole=Math.floor(value/unit),remainder=value%unit,scale=unit/10;
  const tenths=whole*10+Math.floor((remainder+scale/2)/scale);
  const fraction=tenths%10,integer=Math.floor(tenths/10);
  return String(integer)+(fraction===0?'':'.'+String(fraction))+suffix;
}
