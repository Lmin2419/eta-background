// Ported from agent/browser/BrowserWire.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ToolResult } from '../../types';

type Data=Record<string,unknown>;
export function sameDocumentUrl(left:string,right:string):boolean{
  return left.split('#',1)[0]===right.split('#',1)[0];
}
export function browserTitle(title:string):string{
  const safe=title.replace(/[\x00-\x1f\x7f-\x9f]/g,'').replace(/\s+/g,' ').trim();
  return safe.slice(0,160).replace(/[\ud800-\udbff]$/,'');
}
export function invalidBrowserArgument(name:string,args:Data):ToolResult|undefined{
  if(name==='browser_input'&&typeof args.text!=='string')return {ok:false,code:'INVALID_ARGUMENT',message:'text 必须是文本'};
  if(name==='browser_click'||name==='browser_input'){
    for(const key of ['coordinate_x','coordinate_y']){
      const value=args[key];
      if(key in args&&(typeof value!=='number'||!Number.isInteger(value)||value<0||value>2147483647))
        return {ok:false,code:'INVALID_ARGUMENT',message:key+' 必须是合法坐标整数'};
    }
    if(('coordinate_x' in args)!==('coordinate_y' in args))
      return {ok:false,code:'INVALID_ARGUMENT',message:'coordinate_x 与 coordinate_y 必须同时提供'};
  }
  return undefined;
}
const known=['STALE_SNAPSHOT','STALE_ELEMENT','TARGET_OCCLUDED','TARGET_NOT_FOUND','TARGET_DISABLED',
  'TARGET_NOT_EDITABLE','UNSUPPORTED_ELEMENT','SELECTION_REVERTED','STATE_UNCHANGED'];
const failed=(code=''):ToolResult=>({ok:false,code:known.includes(code)?code:'SCRIPT_FAILED'});

// ArkWeb may quote the entire JSON receipt. Accept the direct observation
// returned by our read scripts as well as Android's { ok, value } envelope.
// A page can never inject a new failure code or arbitrary error text.
export function browserEvaluation(raw:string):ToolResult{
  let decoded:unknown;
  try{
    decoded=JSON.parse(raw);
    if(typeof decoded==='string')decoded=JSON.parse(decoded);
  }catch{return failed();}
  if(!decoded||typeof decoded!=='object'||Array.isArray(decoded))return failed();
  const envelope=decoded as Data;
  if('ok' in envelope&&envelope.ok!==true)return failed(String(envelope.code||envelope.error||''));
  const value='ok' in envelope?envelope.value:envelope;
  const data:Data=value==null?{}:Array.isArray(value)?{items:value}:typeof value==='object'?value as Data:{value};
  if(typeof data.title==='string')data.title=browserTitle(data.title);
  return {ok:true,data};
}
