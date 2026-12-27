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

/** 九条线的页面总表。没做完的页 available 是 false，入口不出现；做完一页，只改自己那条线的路由文件。 */
export const PANG_ROUTE_DECLARATIONS:readonly PangRouteDeclaration[] = Object.freeze([
  ...SHELL_ROUTES,...CHAT_ROUTES,...MODEL_ROUTES,...LIBRARY_ROUTES,...DATA_ROUTES,
  ...MEDIA_ROUTES,...TASK_ROUTES,...TOOL_ROUTES,...DESKTOP_ROUTES,
].map(item=>Object.freeze(item)));

// 外壳里早先接好的几页；新页面不用加到这里，走 linePage。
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
      return e.available===(mapped!==null||e.linePage===true)&&e.existingLocalCallback===mapped&&
        !(mapped!==null&&e.linePage===true);
    });
}

/** Look up existing, explicitly mapped native local UI metadata only.
 * Future root UI wiring must still use a fixed callback and validate local arguments. */
export function existingPangLocalRoute(name:unknown):PangRouteDeclaration|undefined{
  if(typeof name!=='string')return undefined;
  const route=PANG_ROUTE_DECLARATIONS.find(item=>item.name===name);
  return route?.available && route.existingLocalCallback!==null?route:undefined;
}
