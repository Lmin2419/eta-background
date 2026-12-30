// Adapted from ui/components/EtaPreferenceRow.kt, EtaPreferenceStyle.kt and
// ui/theme/EtaTypography.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T } from '../../eta/pangTokens';
import { homeSpacing, scaledTextLength } from '../shell/homeType50';

// The Android 200% images have 43dp title lines and 35dp footnote lines.
// These are line boxes, not fixed row heights. Long summaries still wrap.
export function toolFootnoteLine(scale:number):string{
  return scaledTextLength(T.FootnoteLineHeight,T.FootnoteLineHeight,scale,35);
}
export function toolGroupSize(scale:number):string{return scaledTextLength(14,14,scale,25);}
export function toolGroupLine(scale:number):string{return scaledTextLength(16.5,16.5,scale,35);}
export function toolHostLine(scale:number):string{return scaledTextLength(22,22,scale,39);}

export interface ToolHeadingSpacing {top:number;bottom:number;}
export function toolFirstHeadingSpacing(scale:number,server:boolean):ToolHeadingSpacing{
  const progress=homeSpacing(scale);
  return server?{top:3-progress,bottom:5+1.5*progress}:{top:4-2*progress,bottom:3+3.5*progress};
}
// The value has its own line. Move the icon, arrow and title together without
// moving the selected value, reducing the tap area or reflowing later cards.
export function toolMenuHeadingOffset(scale:number):number{return -2.5*homeSpacing(scale);}

export interface ToolRowSpacing {top:number;bottom:number;summaryGap:number;}
export function toolRowSpacing(scale:number,full:boolean,summary:boolean,stacked:boolean):ToolRowSpacing{
  const progress=homeSpacing(scale);
  if(full)return {top:12-progress,bottom:10,summaryGap:4-progress};
  if(stacked)return {top:10+2*progress,bottom:0,summaryGap:2};
  if(summary)return {top:10+progress,bottom:10-progress,summaryGap:2+2*progress};
  return {top:10,bottom:10,summaryGap:2};
}
