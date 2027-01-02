// SubagentActivitySheet.kt and SubagentSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangSpacing } from '../../eta/pangTokens';

// A fitted sheet on a phone grows with its content. Feeding the fitted height
// back to the layout would shrink it every time a search or step is expanded.
export function usesMeasuredSheet(windowWidth:number):boolean {
  return windowWidth>=PangSpacing.ExpandedBreakpoint;
}
export function sheetBodyLimit(windowHeight:number,panelHeight:number,fraction:number):number|undefined {
  const measured=Number.isFinite(panelHeight)&&panelHeight>0;
  if(!(Number.isFinite(windowHeight)&&windowHeight>0))return measured?panelHeight*fraction:undefined;
  return (measured?Math.min(windowHeight,panelHeight):windowHeight)*fraction;
}
