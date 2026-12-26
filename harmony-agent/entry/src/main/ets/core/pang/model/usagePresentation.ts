// Ported WeekChart presentation from app/src/main/kotlin/io/github/mangi/eta/ui/screens/usage/UsageScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LocalUsageDay, LocalUsageSummary, localUsageBarFraction } from '../../eta/presentation/localUsage';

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
export function hasUsageHistory(summary:LocalUsageSummary):boolean {
  return summary.days.some(day=>day.totals.knownTurns>0||day.totals.unknownTurns>0)||summary.models.length>0;
}
