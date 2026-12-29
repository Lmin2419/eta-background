// Ported from ui/AppearanceSettingsScreen.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AppearanceSettings } from '../../eta/appearanceSettings';
export type GlowShape='edge'|'top_bar';
export function glowIndex(s:AppearanceSettings,desktop:boolean):number{
  const enabled=desktop?s.desktopGlowEnabled!==false:s.runtimeGlowEnabled;
  const shape=desktop?s.desktopGlowShape??s.runtimeGlowShape:s.runtimeGlowShape;
  return !enabled?2:shape==='top_bar'?1:0;
}
export function glowPatch(index:number,desktop:boolean):Partial<AppearanceSettings>{
  if(index===2)return desktop?{desktopGlowEnabled:false}:{runtimeGlowEnabled:false};
  if(index!==0&&index!==1)return {};
  const shape:GlowShape=index===1?'top_bar':'edge';
  return desktop?{desktopGlowEnabled:true,desktopGlowShape:shape}:{runtimeGlowEnabled:true,runtimeGlowShape:shape};
}
export function activeGlow(s:AppearanceSettings,running:number,remote:boolean):number{
  const local=running>0?glowIndex(s,false):2;
  const linked=remote?glowIndex(s,true):2;
  return Math.min(local,linked);
}
// A horizontal child (code, pager, scale, splitter) has priority in ArkUI.
// Resolve only a deliberate return gesture on the original destination.
export function swipedBack(enabled:boolean,blocked:boolean,width:number,dx:number,dy:number,vx:number):boolean{
  if(!enabled||blocked||!Number.isFinite(width)||width<=0||!Number.isFinite(dx)||!Number.isFinite(dy))return false;
  return dx>Math.abs(dy)*1.5&&dx>=40&&(dx>=width*.33||vx>=900);
}
