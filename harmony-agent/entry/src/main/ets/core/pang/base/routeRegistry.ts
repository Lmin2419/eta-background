import { PangRouteDeclaration, PANG_ANDROID_ROUTE_NAMES } from './routeContract';
import { SHELL_ROUTES } from './routes/shell';
import { CHAT_ROUTES } from './routes/chat';
import { MODEL_ROUTES } from './routes/model';
import { LIBRARY_ROUTES } from './routes/library';
import { DATA_ROUTES } from './routes/data';
import { MEDIA_ROUTES } from './routes/media';
import { TASK_ROUTES } from './routes/tasks';
import { TOOL_ROUTES } from './routes/tools';
import { DESKTOP_ROUTES } from './routes/desktop';

/** This is a metadata-only registry. It does not change the current stack,
 * expose new routes, invoke callbacks, decode remote requests or run tools. */
export const PANG_ROUTE_DECLARATIONS:readonly PangRouteDeclaration[] = Object.freeze([
  ...SHELL_ROUTES,...CHAT_ROUTES,...MODEL_ROUTES,...LIBRARY_ROUTES,...DATA_ROUTES,
  ...MEDIA_ROUTES,...TASK_ROUTES,...TOOL_ROUTES,...DESKTOP_ROUTES,
].map(item=>Object.freeze(item)));

// Only mappings confirmed in the existing native local shell/controller are
// available metadata. Expanding this table requires a reviewed local route.
const EXISTING_LOCAL_BINDINGS:Readonly<Partial<Record<PangRouteDeclaration['name'],PangRouteDeclaration['existingLocalCallback']>>> = Object.freeze({
  Home:'home',Settings:'settings',AppearanceSettings:'appearance',Memory:'memory',
  ModelProviders:'providers',ModelProviderDetail:'providerDetail',Usage:'localUsage',LocalDiagnostics:'localDiagnostics',
});
export function validPangRouteDeclarations(entries:readonly PangRouteDeclaration[]):boolean{
  const names=new Set(entries.map(e=>e.name));
  return entries.length===PANG_ANDROID_ROUTE_NAMES.length&&names.size===entries.length&&
    PANG_ANDROID_ROUTE_NAMES.every(name=>names.has(name))&&
    entries.every(e=>{
      const mapped=EXISTING_LOCAL_BINDINGS[e.name]??null;
      return e.available===(mapped!==null)&&e.existingLocalCallback===mapped&&
        (!e.available||e.line!=='tools'&&e.line!=='desktop');
    });
}

/** Look up existing, explicitly mapped native local UI metadata only.
 * Future root UI wiring must still use a fixed callback and validate local arguments. */
export function existingPangLocalRoute(name:unknown):PangRouteDeclaration|undefined{
  if(typeof name!=='string')return undefined;
  const route=PANG_ROUTE_DECLARATIONS.find(item=>item.name===name);
  return route?.available && route.existingLocalCallback!==null?route:undefined;
}
