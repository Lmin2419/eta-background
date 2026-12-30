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
export function pangContextRing(usage: AgentContextUsageUi, compacting=false): PangContextRing | null {
  const tokens=usage.contextTokens;
  const window=usage.contextWindow;
  if(tokens===null||window===null||!Number.isSafeInteger(tokens)||!Number.isSafeInteger(window)||tokens<0||window<=0)return null;
  const ratio=tokens/window;
  if(!compacting&&ratio<0.30)return null;
  const progress=Math.min(1,ratio);
  return {progress,percent:Math.floor(progress*100)};
}

/** Local decimal fallback only if the locale formatter is unavailable; no
 * inferred usage or counter is ever substituted. */
export function contextNumberFallback(value:number,minimum:number,maximum:number,grouping:boolean):string{
  if(!Number.isFinite(value)||!Number.isInteger(minimum)||!Number.isInteger(maximum)||minimum<0||maximum<minimum||maximum>2)return '';
  let text=value.toFixed(maximum);
  while(text.includes('.')&&text.length-text.indexOf('.')-1>minimum&&text.endsWith('0'))text=text.slice(0,-1);
  if(text.endsWith('.'))text=text.slice(0,-1);
  if(grouping){
    const pieces=text.split('.');
    pieces[0]=pieces[0].replace(/\B(?=(\d{3})+(?!\d))/g,',');
    text=pieces.join('.');
  }
  return text;
}
