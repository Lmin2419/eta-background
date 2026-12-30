// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/theme/EtaTypography.kt,
// components/HomeEmptyState.kt and app/hub/PangHome.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Large Android headlines grow more slowly than labels. Preserve the measured
// 13–30sp hierarchy and the ratio between a style and its own line height.
export function homeTextLength(base:number,style:number,scale:number):string{
  const large=style===30?36.25:style===28?37:style===26?36:style===17?29:style===16?28:style===15?27:style===13?25:style*2;
  return scaledTextLength(base,style,scale,large);
}

/** Keep the Android headline curve increasing even when 2x is less than 1.3 times the base size. */
export function scaledTextLength(base:number,style:number,scale:number,large:number):string{
  if(!Number.isFinite(scale)||scale<=0||style<=0||large<=0)return base+'fp';
  const start=large/style>1.3?1.3:1.1;
  if(scale<=start)return base+'fp';
  const factor=scale>=2?scale*large/(2*style):start+(scale-start)*(large/style-start)/(2-start);
  return (base*factor)+'vp';
}

/** Progress through large-type adjustments. This affects spacing only. */
export function homeSpacing(scale:number):number{
  return Number.isFinite(scale)?Math.min(1,Math.max(0,(scale-1.3)/0.7)):0;
}

/** Interpolate between the two row heights measured in the Android drawer. */
export function sidebarLineHeight(scale:number):string{
  if(!Number.isFinite(scale)||scale<=1)return '25vp';
  return (scale>2?43*scale/2:25+18*(scale-1))+'vp';
}

// Keep the summary baseline when the row uses tighter leading between
// wrapped title lines. Match scaledTextLength above, including scales over 2.
export function summaryLineGap(large:number,scale:number):number{
  return (43-large)*(Number.isFinite(scale)&&scale>2?scale/2:homeSpacing(scale));
}

// Compensate the first baseline of the tighter, wrapping backup headings.
// This is drawn inside the existing gap above the summary.
export function summaryTitleOffset(large:number,scale:number):number{
  return large===38?2*homeSpacing(scale):0;
}
