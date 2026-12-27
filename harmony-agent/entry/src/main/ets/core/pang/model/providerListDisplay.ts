// Narrow display-only common-list helpers from the fixed Android B1 provider list.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelProfile } from '../../profiles';
import { resolveProviderSource } from '../../eta/providerSourceRegistry';

/** Android shows only the custom host; never expose username, URL path, query or fragment. */
export function providerCustomHost(provider: ModelProfile): string {
  if (provider.isBuiltIn) return '';
  // Match the authority alone. Do not rely on browser URL globals in ArkTS.
  const m = /^https?:\/\/((?:[a-zA-Z0-9.-]+|\[[0-9a-fA-F:]+\]))(?::[0-9]{1,5})?(?:[/?#]|$)/i.exec(provider.baseUrl.trim());
  return m ? m[1].toLowerCase() : '';
}

/** Only displayed row values and stable identity; no profile object, complete address or credential. */
export function providerVisibleRowKey(p:ModelProfile,selectedId:string):string {
  return JSON.stringify([
    p.id,p.name,providerCustomHost(p),resolveProviderSource(p.id,p.baseUrl,p.protocol),
    p.protocol??'chat_completions',p.models?.length||0,p.isBuiltIn===true,p.isEnabled!==false,p.id===selectedId
  ]);
}
/** Ordered membership and displayed revision. Only a search boolean (empty-state label), never query text. */
export function providerVisibleListKey(providers:readonly ModelProfile[],selectedId:string,searching:boolean):string {
  return 'providers-visible:'+JSON.stringify([searching,providers.map(p=>providerVisibleRowKey(p,selectedId))]);
}
