// ChatCommandPanel.kt and EtaTypography.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { display, UIContext } from '@kit.ArkUI';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { providerTextFp } from '../../../core/pang/model/providerSizing';

// API 34 scales smaller labels more than body text. At 200% the reference
// captures measure 25dp, 27dp and 29dp for the three roles, with 51dp rows.
export function panelText53(ui:UIContext,base:number):string{
  const scale=ui.px2vp(ui.fp2px(T.Body))/T.Body;
  const large=base===T.BodyLineHeight?44:base===T.Body?29:base===T.Subhead?27:25;
  return (providerTextFp(base,large,scale)*scale)+'vp';
}

// Interpolate between the two measured baselines. The small role label has
// more ascent than the body, and wrapped body lines have a 44vp pitch at 200%.
export function panelExpansion53(ui:UIContext):number{
  return Math.max(0,Math.min(1,ui.px2vp(ui.fp2px(T.Body))/T.Body-1));
}

export function panelListHeight53(ui:UIContext,height:number):number{
  if(height<=0){
    try{height=ui.px2vp(display.getDefaultDisplaySync().height);}
    catch(_){height=720;}
  }
  // One vp of bottom content padding is already occupied by the panel border.
  return Math.max(96,Math.min(220,height/4))-1;
}

// Keep 48vp touch targets. At double text size a 44vp line plus 7vp
// of combined vertical inset matches the measured single and wrapped rows.
// Keep the fourth vp below the baseline, including when the list is at its end.
export function panelRowTop53(ui:UIContext):number{
  return 4-panelExpansion53(ui);
}
