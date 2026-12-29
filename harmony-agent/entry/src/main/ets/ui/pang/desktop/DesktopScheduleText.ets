// DesktopScheduleText and DesktopSessionsScreen @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UIContext } from '@kit.ArkUI';
import { scheduleMoment } from '../../../core/pang/desktop/desktopSchedules';

export function scheduleLocale(ui:UIContext):string{
  // Match the active bundle even when its language differs from the device.
  try{return ui.getHostContext()?.resourceManager.getStringSync($r('app.string.pang_local_diag_locale').id)||'zh-Hans';}
  catch(_){return 'zh-Hans';}
}

export function scheduleSeparator(ui:UIContext,locale:string):string{
  const fallback=locale==='en'?', ':'、';
  try{return ui.getHostContext()?.resourceManager.getStringSync($r('app.string.speech_list_separator').id)||fallback;}
  catch(_){return fallback;}
}

export function scheduleDateText(ui:UIContext,stamp:string):string{
  if(!stamp)return '';
  let pattern:string|undefined;
  try{pattern=ui.getHostContext()?.resourceManager.getStringSync($r('app.string.desktop_when_date_pattern').id);}
  catch(_){pattern=undefined;}
  const when=scheduleMoment(stamp,scheduleLocale(ui),Date.now(),pattern);
  if(!when)return '';
  if(Math.abs(when.offset)>1)return when.text;
  const label=when.offset===0?$r('app.string.desktop_when_today'):when.offset===1?
    $r('app.string.desktop_when_tomorrow'):$r('app.string.desktop_when_yesterday');
  try{return ui.getHostContext()?.resourceManager.getStringSync(label.id,when.text)||when.text;}
  catch(_){return when.text;}
}

// Keep the picker names and glyphs in the active ArkUI resource bundle.
// Component rendering can have a language different from the host context.
export function scheduleDayLabel(day:number):Resource{
  const names:Resource[]=[$r('app.string.pang_weekday_long_1'),$r('app.string.pang_weekday_long_2'),
    $r('app.string.pang_weekday_long_3'),$r('app.string.pang_weekday_long_4'),$r('app.string.pang_weekday_long_5'),
    $r('app.string.pang_weekday_long_6'),$r('app.string.pang_weekday_long_7')];
  return names[day-1];
}
export function scheduleDayGlyph(day:number):Resource{
  const glyphs:Resource[]=[$r('app.string.port_day_0'),$r('app.string.port_day_1'),$r('app.string.port_day_2'),
    $r('app.string.port_day_3'),$r('app.string.port_day_4'),$r('app.string.port_day_5'),$r('app.string.port_day_6')];
  return glyphs[day-1];
}
