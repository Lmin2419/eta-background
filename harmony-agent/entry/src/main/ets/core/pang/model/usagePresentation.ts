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
/** Compose remembers the selected day against the full days list. One changed
 * day can rescale every bar, even when all other totals are unchanged.
 * Use only the seven calendar buckets, never model labels or conversation data. */
export function usageWeekKey(summary:LocalUsageSummary):string{
  return renderKey('usage-week',summary.days);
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

/** Android WeekChart uses TextStyle.NARROW weekday labels on the axis.
 * Known app languages have the matching one-character labels even if the
 * Previewer formatter is unavailable. Other locales may supply a real
 * narrow formatter; a numeric day is a truthful compact fallback.
 * Selected date/table/accessibility text are separate and retain full dates.
 */
export function usageAxisWeekday(day:LocalUsageDay,language:string,localize?:(date:Date,language:string)=>string):string{
  const fallback=Number.isSafeInteger(day.day)&&day.day>=1&&day.day<=31?String(day.day):'—';
  const match=/^(\d{4})-(\d{2})-(\d{2})$/.exec(day.key);
  if(!match)return fallback;
  const year=Number(match[1]),month=Number(match[2]),dateDay=Number(match[3]);
  const date=new Date(0);
  date.setHours(12,0,0,0);date.setFullYear(year,month-1,dateDay);
  if(!Number.isFinite(date.getTime())||date.getFullYear()!==year||date.getMonth()+1!==month||date.getDate()!==dateDay||
    month!==day.month||dateDay!==day.day)return fallback;
  const index=date.getDay();
  if(/^zh(?:[-_]|$)/i.test(language))return ['日','一','二','三','四','五','六'][index];
  if(/^en(?:[-_]|$)/i.test(language))return ['S','M','T','W','T','F','S'][index];
  try{
    const label=localize?.(date,language);
    if(typeof label==='string'&&label.trim()&&Array.from(label.trim()).length<=2)return label.trim();
  }catch(_){}
  return fallback;
}
