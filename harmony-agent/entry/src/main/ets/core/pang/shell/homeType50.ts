// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/theme/EtaTypography.kt,
// components/HomeEmptyState.kt and app/hub/PangHome.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Large Android headlines grow more slowly than labels. Preserve the measured
// 13/16/26sp hierarchy and the ratio between a style and its own line height.
export function homeTextLength(base:number,style:number,scale:number):string{
  if(!Number.isFinite(scale)||scale<=0||style<=0||scale<=1.3)return base+'fp';
  const large=style===26?36:style===16?28:style===13?25:style*2;
  const factor=scale>=2?scale*large/(2*style):1.3+(scale-1.3)*(large/style-1.3)/0.7;
  return (base*factor)+'vp';
}

/** Progress through large-type adjustments. This affects spacing only. */
export function homeSpacing(scale:number):number{
  return Number.isFinite(scale)?Math.min(1,Math.max(0,(scale-1.3)/0.7)):0;
}
