// Ported from agent/voice/EtaAssistantOverlayService.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {safeMarkdownWebUrl} from '../chat/markdownWebLink';

export interface AssistantLinkHost { active():boolean; open(url:string):void; }
export interface AssistantTarget { action:string; uri:string; }

// Resolve a user-confirmed destination for an external UI only. None of
// these operations transmits a message, places a call or grants file access.
export function assistantTarget(input:string):AssistantTarget|undefined{
  const raw=input.trim();
  if(!raw||/[\s\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069\\]/.test(raw)||
    /%(?![0-9a-f]{2})|%(?:0[0-9a-f]|1[0-9a-f]|7f|5c)/i.test(raw))return;
  const colon=raw.indexOf(':');if(colon<1)return;
  const scheme=raw.slice(0,colon).toLowerCase(),body=raw.slice(colon+1),uri=scheme+':'+body;
  if(scheme==='http'||scheme==='https'){
    if(!safeMarkdownWebUrl(uri))return;
    return {action:'ohos.want.action.viewData',uri};
  }
  if(scheme==='mailto'&&/^[^/?#<>@]+@[^/?#<>@]+(?:\?[^<>#]*)?$/.test(body))
    return {action:'ohos.want.action.viewData',uri};
  if(scheme==='tel'&&/^\+?[0-9().-]+$/.test(body)&&/[0-9]/.test(body))return {action:'ohos.want.action.dial',uri};
  return;
}
export async function openAssistantTarget(input:string,dismiss:()=>boolean,open:(target:AssistantTarget)=>Promise<void>,
  failed:()=>void):Promise<void>{
  const target=assistantTarget(input);
  if(!target||!dismiss())return;
  try{await open(target);}catch(_){failed();}
}
