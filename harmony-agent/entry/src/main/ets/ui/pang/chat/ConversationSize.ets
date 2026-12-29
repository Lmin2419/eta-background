// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/theme/EtaTypography.kt
// and components/AgentChatBody.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UIContext } from '@kit.ArkUI';
import { PangTypography as T } from '../../../core/eta/pangTokens';

// Android uses nonlinear sizing for large text. In DeviceModeScreensTest,
// 17sp body type at 200% measures 29dp. Keep the entire paragraph on the
// same scale, including list labels, line metrics and the bubble's intrinsic
// width. Larger accessibility settings continue to increase the text size.
export function conversationLength(ui:UIContext,base:number):number{
  const scaled=ui.px2vp(ui.fp2px(T.Body))/T.Body;
  const scale=scaled<=1.3?scaled:scaled>=2?scaled*29/(2*T.Body):
    1.3+(scaled-1.3)*(29/T.Body-1.3)/0.7;
  return base*scale;
}
export function conversationSize(ui:UIContext,base:number):string{
  return conversationLength(ui,base)+'vp';
}
