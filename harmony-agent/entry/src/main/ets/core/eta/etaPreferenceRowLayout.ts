// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaPreferenceRow.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPreferenceDefaults as P, EtaComponentSizes as S, EtaComponentBehavior as B } from './tokens';
export class PreferenceRowMeasure {
  leadingWidth = 0;
  available = 0;
  actionGap = 0;
  actionMaxWidth = 0;
  titleMaxWidth = 0;
}

// The menu's 38% is relative to the row content *after* its action margin.
// A nested 100% in ArkUI still uses the whole row as its percent reference.
export function settingsMenuWidth(rowWidth:number):number{
  return Math.max(S.Dp6,(rowWidth-2*P.SidePadding-S.Dp12)*0.38);
}

/** Content width excludes the row's horizontal padding, exactly as Compose's Layout constraints. */
export function measurePreferenceRow(contentWidth: number, leadingWidth: number | null, hasActions: boolean, measuredActionWidth = 0): PreferenceRowMeasure {
  const result = new PreferenceRowMeasure();
  result.leadingWidth = leadingWidth === null ? 0 : leadingWidth + P.IconTextGap;
  result.available = Math.max(0, contentWidth - result.leadingWidth);
  result.actionGap = hasActions ? Math.min(S.Dp12, result.available) : 0;
  result.actionMaxWidth = hasActions ? Math.floor((result.available - result.actionGap) * B.ActionWidthFraction) : 0;
  result.titleMaxWidth = Math.max(0, result.available - result.actionGap - Math.min(measuredActionWidth, result.actionMaxWidth));
  return result;
}

// EtaPreferenceRow.kt @ bc970716. With a fixed list of choices the full
// title can be measured before choosing a value. Give a short title just its
// own width, or at least 55% of the shared width when the title wraps.
// Keep the regular 38% for menus without measured text.
export function measuredChoiceMenu(rowWidth:number,hasLeading:boolean,titleWidth:number):number{
  if(!(titleWidth>0)||!Number.isFinite(titleWidth))return settingsMenuWidth(rowWidth);
  const layout=measurePreferenceRow(rowWidth-2*P.SidePadding,hasLeading?P.IconSize:null,true);
  const shared=layout.available-layout.actionGap;
  const keep=Math.min(Math.ceil(titleWidth),Math.floor(shared*(1-B.ActionWidthFraction)));
  return Math.max(S.Dp6,shared-keep);
}

// The ArkUI ellipsis consumes a full em. If a long value would lose one
// whole glyph to rounding, share that small shortfall over its visible text.
// Keep the menu box, font size, accessibility label and arrow unchanged.
export function choiceLetterSpacing(width:number,natural:number,em:number):number{
  if(!Number.isFinite(width)||!Number.isFinite(natural)||!Number.isFinite(em)||
    width<=0||natural<=width||em<=0)return 0;
  const count=Math.ceil(width/em);
  const shortfall=count*em-width;
  if(count<3||shortfall<=0||shortfall>em/8)return 0;
  return -Math.min(em/16,shortfall);
}

// EtaDropdownPreference.kt uses a single label with ordinary spaces. With
// Android 14 Roboto at 15sp the space advances 508/2048 em and a digit
// 1151/2048 em. ArkUI rounds each number to its own text box. The closest
// half-vp margin for both one and two digits is 3.5vp. Keep the existing
// narrow fallback, stacked value, and unrelated menu layouts.
export function choiceUnitSpacing(menu:number,scale:number,measured:boolean):number{
  if(scale>0&&scale<=1.3&&menu>0&&menu<98)return S.Dp2;
  return measured&&scale===1?3.5:S.Dp4;
}

export interface PreferenceActionBounds { gap:number; maxWidth:number|string }
// The first layout runs before area events. Give ArkUI the same proportional
// constraint immediately, then use the rounded measured limit for custom icons.
export function preferenceActionBounds(width:number|null,leading:number|null,menu:boolean,measuredMenu:number=0):PreferenceActionBounds{
  const menuLimit:number|string=measuredMenu>0?measuredMenu:'38%';
  const icon=leading===null?null:leading>0?leading:P.IconSize;
  if(width===null){
    const inset=S.Dp12+(icon===null?0:icon+P.IconTextGap);
    const scaled=Math.round(inset*B.ActionWidthFraction*100)/100;
    return {gap:S.Dp12,maxWidth:menu?menuLimit:'calc('+100*B.ActionWidthFraction+'% - '+scaled+'vp)'};
  }
  const layout=measurePreferenceRow(width,icon,true);
  return {gap:layout.actionGap,maxWidth:menu?menuLimit:layout.actionMaxWidth};
}
