// Embedded browser integration. Page snapshots and references expire with the visible panel.
import { BROWSER_TOOLS, BrowserTools, invalidBrowserArgument } from '../../browser';
import { ChatTools } from '../../foundation/chatTools';
import { ApproveTool } from '../../foundation/productTools';
import { publicHttpsUrl } from '../../webTools';

export function browserAddress(input:string):string{
  const text=input.trim();
  const addr=publicHttpsUrl(text.includes('://')?text:'https://'+text);
  const match=/^https:\/\/([a-z0-9.-]+)(?::([0-9]{1,5}))?(?:\/|$)/i.exec(addr);
  const host=match?.[1].toLowerCase()||'';
  if(!host.includes('.')||host.endsWith('.local')||host.endsWith('.localhost')||!/[a-z]$/i.test(host)||
    host.split('.').some(s=>!s||s[0]==='-'||s.endsWith('-'))||(match?.[2]&&(Number(match[2])>65535||Number(match[2])<1)))
    throw Error('需要公开 HTTPS 网页地址');
  return addr;
}
// BrowserWebViewController @ bc970716. This classifies external app routes
// only. The independent public-HTTPS check still gates every actual navigation.
export function isExternalAppScheme(url:string):boolean{
  const scheme=/^([a-z][a-z0-9+.-]*):/i.exec(url.trim())?.[1].toLowerCase();
  return !!scheme&&!['http','https','about','data','blob','javascript'].includes(scheme);
}
// Only ArkWeb's empty document and the same public HTTPS addresses accepted on entry
// are valid navigation destinations. Never hand a non-web scheme to another app.
export function browserNavigationAllowed(url:string):boolean{
  if(url==='about:blank')return true;
  if(!url.startsWith('https://'))return false;
  try{browserAddress(url);return true;}catch{return false;}
}
export function rememberSite(sites:string[],url:string):string[]{
  const origin=browserAddress(url).split('/').slice(0,3).join('/');
  return [...sites.filter(s=>s!==origin),origin].slice(-6);
}
export function chatBrowser(tools:BrowserTools,available:()=>boolean,approve:ApproveTool):ChatTools{
  return {definitions:available()?BROWSER_TOOLS:[],device:{
    invalidate:()=>tools.invalidate(),
    async execute(name,args,control){
      await control.checkpoint();
      if(!available())return {ok:false,code:'BROWSER_CLOSED'};
      const invalid=invalidBrowserArgument(name,args);if(invalid)return invalid;
      if(name==='browser_open'){
        if(typeof args.url==='string'&&isExternalAppScheme(args.url))return {ok:false,code:'EXTERNAL_SCHEME_BLOCKED'};
        browserAddress(publicHttpsUrl(args.url));
      }
      if(name==='browser_input'||name==='browser_click'){
        const label=name==='browser_input'?'在当前网页输入文字':'点击当前网页控件';
        if(!await approve(label,args))return {ok:false,code:'DENIED'};
      }
      control.check();
      if(!available())return {ok:false,code:'BROWSER_CLOSED'};
      return tools.execute(name,args,control);
    }
  }};
}
