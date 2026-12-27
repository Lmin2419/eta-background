// Ported from the page projection and Settings category replacement in
// app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppRoot.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Screen, PangLocalPanel } from '../../eta/etaShellNavigation';
import type { PangSettingsCategoryKey } from '../base/routeContract';
export type WorkspaceListPage='chat'|'settings'|'none';
/** Currently only the chat and settings lists have candidate implementations.
 * A nested page must not keep actions from the old workspace active. */
export function workspaceListPage(screen:Screen,panel:PangLocalPanel|null,linePageCount:number):WorkspaceListPage {
  if(linePageCount!==0)return 'none';
  if(screen==='chat'&&!panel)return 'chat';
  if(screen==='settings'&&(!panel||panel.kind==='settingsCategory'))return 'settings';
  return 'none';
}
/** Actually visible Android labels, with the list heading as accessibility
 * context so the same action inside the detail/compact drawer stays distinct. */
export function workspaceAccessibleLabel(section:string,row:string):string{
  return section&&row?section+' · '+row:row||section;
}

/** The verified workspace prototype only opens ordinary local Settings categories.
 * Keep the normal settings navigation (including other owners' categories)
 * untouched. Do not expose Computer, PhoneTasks, or execution/permission pages. */
export function workspaceSettingsCategoryAllowed(key:unknown):key is PangSettingsCategoryKey{
  return key==='Models'||key==='Conversation'||key==='General'||key==='About';
}
