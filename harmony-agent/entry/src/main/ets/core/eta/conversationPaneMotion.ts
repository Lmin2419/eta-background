// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ConversationPaneMotion.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangMotion } from './pangTokens';
import { EtaPaneDefaults } from './tokens';

export interface ConversationPaneMotion { progress: number; foregroundOffset: number; panelOffset: number; }
export function conversationPaneMotion(offset: number, paneWidth: number): ConversationPaneMotion {
  const width = Number.isFinite(paneWidth) && paneWidth > 0 ? paneWidth : 0;
  const displacement = Number.isFinite(offset) ? Math.min(width, Math.max(0, offset)) : 0;
  return { progress: width > 0 ? displacement / width : 0, foregroundOffset: displacement, panelOffset: displacement - width };
}

// ConversationSidePaneScaffold.kt uses EtaMotion's follow spring, stopping
// within half a physical pixel. ArkUI springCurve needs an explicit time.
export interface ConversationPaneSpring { stiffness:number; damping:number; duration:number; }
export function conversationPaneSpring(distancePx:number):ConversationPaneSpring {
  const stiffness=PangMotion.FollowStiffness;
  const ratio=PangMotion.FollowDamping;
  const decay=ratio*Math.sqrt(stiffness);
  // From rest, the underdamped displacement envelope is
  // |x(0)| exp(-decay*t) / sqrt(1-ratio²). Use its last subpixel crossing.
  const distance=Number.isFinite(distancePx)?Math.abs(distancePx):0;
  const threshold=EtaPaneDefaults.SettleVisibilityThresholdPx;
  const duration=distance<=threshold?0:
    Math.ceil(1000*Math.log(distance/(threshold*Math.sqrt(1-ratio*ratio)))/decay);
  return {stiffness,damping:2*decay,duration};
}
