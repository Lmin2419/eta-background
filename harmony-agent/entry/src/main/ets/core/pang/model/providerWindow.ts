// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppTheme.kt
// compactWindowDensity @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export function providerWindowScale(availableWidth:number):number{
  if(!Number.isFinite(availableWidth)||availableWidth<=0||availableWidth>=320)return 1;
  return Math.max(0.7,availableWidth/320);
}
