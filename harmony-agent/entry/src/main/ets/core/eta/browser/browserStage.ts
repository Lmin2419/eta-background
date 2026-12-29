// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/{AgentBrowserScreen,BrowserAddressTarget}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { browserAddress } from '../../pang/tools/chatBrowser';

export function userBrowserTarget(input:string):string{
  const text=input.trim();
  if(!text||/[\u0000-\u001f\u007f]/.test(text))throw Error('INVALID_ADDRESS');
  // An explicit scheme or address can never fall through to a search.
  if(/^[a-z][a-z0-9+.-]*:/i.test(text)||!(/\s/.test(text))&&
    (/^[^/?#]*[.:@]/.test(text)||/^localhost(?:[/?#]|$)/i.test(text)))return browserAddress(text);
  return browserAddress('https://www.google.com/search?q='+encodeURIComponent(text));
}
export function browserDisplayHost(url:string):string{
  try{return browserAddress(url).split('/')[2].replace(/^www\./i,'');}catch{return '';}
}

export interface BrowserCleanup {
  closePages():void;
  clearCookies():Promise<void>;
  clearStorage():void;
  clearCache():void;
  clearSites():void;
}
export async function clearBrowserData(port:BrowserCleanup):Promise<boolean>{
  // Invalidate every outstanding action before touching persistent data.
  // A failure in one store does not leave the remaining stores untouched.
  let ok=true;
  try{port.closePages();}catch{ok=false;}
  try{await port.clearCookies();}catch{ok=false;}
  try{port.clearStorage();}catch{ok=false;}
  try{port.clearCache();}catch{ok=false;}
  try{port.clearSites();}catch{ok=false;}
  return ok;
}
