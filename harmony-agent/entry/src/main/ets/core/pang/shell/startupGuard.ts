// Ported from agent/runtime/StartupGuard.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LocalExitCategory } from '../../diagnostic/localReport';

export const stableAfterMs=15000;
export interface StartupMark {early:number;pending:boolean}
export function nextStartup(previous:StartupMark,exit:LocalExitCategory|undefined):StartupMark{
  const crash=exit==='nativeCrash'||exit==='jsError'||exit==='notResponding';
  const count=Number.isSafeInteger(previous.early)&&previous.early>=0?previous.early:0;
  return {early:previous.pending&&crash&&Number.isSafeInteger(count+1)?count+1:count,pending:true};
}
export function safeStartup(mark:StartupMark):boolean{return mark.early>=2;}
