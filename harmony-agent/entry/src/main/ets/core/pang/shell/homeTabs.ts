// MainHub.kt and PangTabBar.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type PangHubTab='chat'|'projects'|'gallery'|'tasks';
export type PangDisplayTab=PangHubTab|'desktop';
/** The existing artifact library may leave the third slot only when both
 * real destinations are wired; never show a disabled or fictitious Desktop. */
export function pangDisplayTabs(hasDesktop:boolean,galleryInSidebar:boolean):PangDisplayTab[]{
  return ['chat','projects',hasDesktop&&galleryInSidebar?'desktop':'gallery','tasks'];
}
