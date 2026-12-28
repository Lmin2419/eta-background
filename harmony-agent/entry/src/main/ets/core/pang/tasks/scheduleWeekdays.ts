// Ported from ScheduledTaskEditorScreen.kt and EtaWeekdayPicker.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

/** ISO weekdays are Monday through Sunday. Keep the original selection
 * intact when the last chosen day is tapped. */
export function toggleScheduleDay(days:number[],day:number):number[]|null{
  if(!Number.isInteger(day)||day<1||day>7)return null;
  const next=days.includes(day)?days.filter(v=>v!==day):days.concat(day).sort();
  return next.length?next:null;
}

/** A valid $r rendered in a Text component may still resolve to an empty
 * synchronous string. Match the port_day_0...6 resources in that case. */
export function scheduleDayShortName(day:number,language:string,nativeLabel:string):string{
  if(nativeLabel.trim())return nativeLabel;
  const labels=/^en(?:[-_]|$)/i.test(language)?'MTWTFSS':'一二三四五六日';
  return labels[day-1]||String(day);
}
