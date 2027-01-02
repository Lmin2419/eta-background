// Ported from ui/screens/memory/AgentMemoryScreen.kt and ui/components/EtaButtonPair.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

/** Height is the content viewport after the safe area and keyboard have been taken out. */
export function memoryDocumentHeight53(height:number,keyboard:boolean,fontScale:number):number|undefined{
  const scale=Number.isFinite(fontScale)?Math.max(1,fontScale):1;
  if(!Number.isFinite(height)||height<=0||height>=(keyboard?260:500)*scale)return undefined;
  return Math.max(height,180*scale);
}

export function pairIntrinsic53(first:number,second:number):number{
  return Math.max(first,second);
}
