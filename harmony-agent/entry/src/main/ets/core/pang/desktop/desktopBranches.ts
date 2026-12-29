// DesktopChatProjector.kt branchPoints, DesktopChatScreen.kt and DesktopBridgeProtocol.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskFrame, str } from './desktopControls';
import type { DeskMessage } from './desktopClient';

export interface DesktopUpload {name:string;data:string}
export const desktopFileCount=8;
export const desktopFileBytes=14_000_000;
export function filesAllowed(files:DesktopUpload[]):boolean{
  return files.length<=desktopFileCount&&files.every(f=>!!f.data&&!!f.name&&!/[\\/\u0000-\u001f]/.test(f.name)&&/^[a-zA-Z0-9+/]+={0,2}$/.test(f.data))
    &&files.reduce((n,f)=>n+f.data.length,0)<=desktopFileBytes;
}
export interface DeskRewind {at?:number;text:string;images:string[];files:string[]}
export interface BranchResult {id:string;moved:boolean;sent:boolean;hadFiles:boolean}
export function createdSession(data:DeskFrame|null):string{
  const id=str(data?.sessionId);
  return id.trim()&&!['null','undefined'].includes(id)?id:'';
}
export function recoveredSession(op:string,code:string,message:string):string{
  if(!['sessions.create','sessions.fork'].includes(op)||code!=='session/workspace-attach-failed')return '';
  const match=/^session "([A-Za-z0-9_-]{1,160})" was (?:created|forked) but could not attach to workspace "[^"\r\n]+":/.exec(message);
  return match?createdSession({sessionId:match[1]}):'';
}
function prompt(rows:DeskMessage[],before:number):DeskRewind{
  return {at:before>=0?before:undefined,text:rows.map(r=>r.prompt??r.text).filter(t=>!!t.trim()).join('\n\n'),
    images:rows.flatMap(r=>r.images).slice(0,6),files:rows.flatMap(r=>r.uploads||[])};
}
export function rewindPoint(items:DeskMessage[],target:number):DeskRewind|undefined{
  let start:number|undefined,opening=false,reply=false;
  let users:DeskMessage[]=[];
  for(const item of items){
    if(item.kind==='turn_start'){start=item.seq;opening=true;users=[];reply=false;}
    if(item.kind==='user'){
      if(item.seq===target)return prompt([item],(opening&&start!==undefined?start:item.seq)-1);
      if(opening)users.push(item);
    }
    if(item.kind==='assistant'){
      opening=false;
      if(item.seq===target&&item.text.trim())reply=true;
    }
    if(item.kind==='turn_end'){
      if(reply&&start!==undefined&&users.length)return prompt(users,start-1);
      start=undefined;opening=false;users=[];reply=false;
    }
  }
  return;
}
