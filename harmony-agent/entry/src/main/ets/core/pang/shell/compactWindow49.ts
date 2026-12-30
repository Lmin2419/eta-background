// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppTheme.kt
// and ui/components/AgentChatInputBar.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
/** Use physical window pixels, never a vp width that was already adjusted. */
export function compactDensity49(platform:number,windowPx:number):number{
  if(!Number.isFinite(platform)||platform<=0)throw Error('DISPLAY_DENSITY');
  if(!(windowPx>0)||!Number.isFinite(windowPx)||windowPx>=platform*320)return platform;
  return Math.max(platform*0.7,windowPx/320);
}
export function chatInputLines49(heightVp:number,ime:boolean):number{
  return !(heightVp>0)||heightVp>=560?8:ime?3:5;
}

/** PangHome.kt @ bc970716. Preserve physical touch bounds while leaving the icons at layout density. */
export function homeTouchHeight(unitRatio:number,normal:number=48):number{
  const physical=Number.isFinite(unitRatio)?44*unitRatio:0;
  return physical>48?Math.max(physical,normal):normal;
}

/** The normal chevron center is the 8dp inset plus half of a 48dp target.
 * Keep it aligned as the target expands, without shifting its hit region. */
export function expandedBackMargin(unitRatio:number):number{
  const target=homeTouchHeight(unitRatio);
  return target>48?Math.max(0,32*unitRatio-8-target/2):0;
}

// The outer 44dp target stays centered. Optically align the left-facing
// chevron on the reduced-density cover without changing its hit bounds.
export function coverChevronOffset(unitRatio:number):number{
  return Math.min(3,(homeTouchHeight(unitRatio)-48)/2);
}
