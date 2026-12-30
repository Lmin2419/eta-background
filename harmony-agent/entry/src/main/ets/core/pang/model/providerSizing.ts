// MiuixScaffold.kt and EtaSegmented.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaPageDefaults } from '../../eta/tokens';

// The scaffold centers content first, then leaves 8dp more on both sides of a wide page.
export function providerSideInset(width:number):number {
  if (!Number.isFinite(width) || width < EtaPageDefaults.WideScreenMinWidth) return 0;
  return Math.max(0, (width - EtaPageDefaults.MaxPageContentWidth) / 2) + 8;
}

// Reproduce the same non-linear size curve as the provider list. Return fp so
// the control still follows user font changes beyond the 200% Android sample.
export function providerTextFp(base:number, doubled:number, scale:number):number {
  if (!Number.isFinite(scale) || scale <= 1.3) return base;
  if (scale >= 2) return doubled / 2;
  return (base * 1.3 + (doubled - base * 1.3) * (scale - 1.3) / 0.7) / scale;
}

// The larger caption keeps air above it and below it when the adjoining
// form fields switch from horizontal to stacked labels. Do not touch phone rows.
export function providerCaptionInset(scale:number):number {
  return Number.isFinite(scale) ? 8 * Math.max(0,scale-1.3) / 0.7 : 0;
}

export interface CatalogTitleInsets { left:number;right:number }

// The import count grows after Select all. Reserve its final width before
// measuring the heading so the name remains in the same place. Center it
// when possible. On tight screens use the space beside the back button.
export function catalogTitleInsets(width:number,actualAction:number,longestAction:number,title:number):CatalogTitleInsets {
  const minimum=48+12;
  const measured=Number.isFinite(actualAction)?actualAction:0;
  if(!Number.isFinite(width)||width<=0){
    const inset=Math.max(minimum,measured+12);
    return {left:inset,right:inset};
  }
  const room=Math.max(0,(width-16)*0.42);
  const expected=Number.isFinite(longestAction)?Math.ceil(longestAction)+20:0;
  const right=Math.max(minimum,Math.min(room,Math.max(measured,expected))+12);
  const needed=Number.isFinite(title)?Math.ceil(title)+2:0;
  return {left:Math.max(minimum,Math.min(right,width-right-needed)),right};
}
