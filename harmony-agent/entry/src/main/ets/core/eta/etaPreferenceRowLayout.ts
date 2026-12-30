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

export interface PreferenceActionBounds { gap:number; maxWidth:number|string }
// The first layout runs before area events. Give ArkUI the same proportional
// constraint immediately, then use the rounded measured limit for custom icons.
export function preferenceActionBounds(width:number|null,leading:number|null,menu:boolean):PreferenceActionBounds{
  const icon=leading===null?null:leading>0?leading:P.IconSize;
  if(width===null){
    const inset=S.Dp12+(icon===null?0:icon+P.IconTextGap);
    const scaled=Math.round(inset*B.ActionWidthFraction*100)/100;
    return {gap:S.Dp12,maxWidth:menu?'38%':'calc('+100*B.ActionWidthFraction+'% - '+scaled+'vp)'};
  }
  const layout=measurePreferenceRow(width,icon,true);
  return {gap:layout.actionGap,maxWidth:menu?'38%':layout.actionMaxWidth};
}
