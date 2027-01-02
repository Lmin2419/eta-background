// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/theme/EtaMotion.kt and ui/components/EtaLazyItemMotion.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { curves } from '@kit.ArkUI';
import { PangMotion as M } from '../../../core/eta/pangTokens';

/** Do not animate a removed reference or move a provider through the fixed catalog title. */
export function listContentFade53(fadeOut:boolean):TransitionEffect{
  const enter=M.EmphasizedDecelerate,leave=M.Accelerate;
  const start=TransitionEffect.opacity(0).animation({
    duration:M.Medium,curve:curves.cubicBezierCurve(enter[0],enter[1],enter[2],enter[3])
  });
  const end=fadeOut?TransitionEffect.opacity(0).animation({
    duration:Math.floor(M.Medium*0.7),curve:curves.cubicBezierCurve(leave[0],leave[1],leave[2],leave[3])
  }):TransitionEffect.IDENTITY;
  return TransitionEffect.asymmetric(start,end);
}
