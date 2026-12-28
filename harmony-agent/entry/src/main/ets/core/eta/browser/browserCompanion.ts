// Ported from ui/components/AgentChatBody.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Measure the content offered by the shell, after any permanent rail or pane.
export function browserCompanionPaneWidth(chatAreaWidth:number):number{
  if(!Number.isFinite(chatAreaWidth)||chatAreaWidth<840)return 0;
  return Math.min(540,Math.max(380,chatAreaWidth*0.44));
}
