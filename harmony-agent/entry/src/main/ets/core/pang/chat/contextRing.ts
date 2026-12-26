// Ported visible-ring threshold and accessibility progress from HomeConversationTopBar.kt
// and AgentChatModelControls.kt at bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentContextUsageUi } from '../../eta/modelPicker';

export interface PangContextRing {
  progress: number;
  percent: number;
}

/** Only measured, identity-bound context usage from the existing controller.
 * An unknown input or model window is not zero; hide instead of inventing data.
 * The source ring and its percentage saturate at 100%; raw counts are untouched.
 * This visual projection does not initiate or infer compaction. */
export function pangContextRing(usage: AgentContextUsageUi): PangContextRing | null {
  const tokens=usage.contextTokens;
  const window=usage.contextWindow;
  if(tokens===null||window===null||!Number.isSafeInteger(tokens)||!Number.isSafeInteger(window)||tokens<0||window<=0)return null;
  const ratio=tokens/window;
  if(ratio<0.30)return null;
  const progress=Math.min(1,ratio);
  return {progress,percent:Math.floor(progress*100)};
}
