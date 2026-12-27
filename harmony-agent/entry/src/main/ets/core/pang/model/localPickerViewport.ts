// Local ArkUI sizing adapter for the preset-before-model grouping in
// app/src/main/kotlin/io/github/mangi/eta/ui/components/HomeConversationTopBar.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaComponentSizes as S } from '../../eta/tokens';

/** Preserve the old model-only quick popup height. Reserve each visible preset's
 * up-to-two title lines, one summary line, row padding and divider. Text heights
 * come from the actual font scale. Never grow beyond the composer-space cap;
 * large/short-screen lists keep their existing scrolling behavior. */
export function localQuickPickerHeight(baseVp:number,availableVp:number,presetCount:number,titleFontVp:number,summaryFontVp:number):number{
  const base=Math.max(S.Dp40,Number.isFinite(baseVp)?baseVp:S.Dp40);
  const available=Math.max(S.Dp40,Number.isFinite(availableVp)?availableVp:S.Dp40);
  const count=Number.isSafeInteger(presetCount)?Math.max(0,Math.min(128,presetCount)):0;
  if(count===0)return Math.min(available,base);
  const title=Number.isFinite(titleFontVp)?Math.max(0,titleFontVp):0;
  const summary=Number.isFinite(summaryFontVp)?Math.max(0,summaryFontVp):0;
  // Font size is not line-box height; 1.25 allows baseline/descender space.
  // Row title is bounded to two lines, summary to one (as the actual row).
  const row=Math.max(S.Dp44,Math.ceil((2*title+summary)*1.25+S.Dp2+2*S.Dp11));
  return Math.min(available,base+count*row+S.Dp2);
}
