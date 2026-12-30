// Ported from ui/components/{EtaDropdownPreference,EtaTextField}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T } from '../../eta/pangTokens';
import { homeTextLength, scaledTextLength } from '../shell/homeType50';

export interface ImageTypography {
  stack:boolean;
  title:string;
  titleLine:string;
  value:string;
  valueLine:string;
  input:string;
  inputLine:string;
}
export function imageTypography(scale:number):ImageTypography{
  return {
    stack:Number.isFinite(scale)&&scale>1.3,
    title:homeTextLength(T.RowTitle,T.RowTitle,scale),
    titleLine:scaledTextLength(T.RowTitleLineHeight,T.RowTitleLineHeight,scale,43),
    value:homeTextLength(T.Subhead,T.Subhead,scale),
    valueLine:homeTextLength(T.SubheadLineHeight,T.Subhead,scale),
    input:homeTextLength(T.Body,T.Body,scale),
    inputLine:homeTextLength(T.BodyLineHeight,T.Body,scale)
  };
}
