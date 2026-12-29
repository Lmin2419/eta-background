// Ported from ui/components/HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ShellState } from '../../foundation/controller';
import type { DesktopReferenceRow } from '../desktop/desktopReference';
export interface HomeCompletion {id:string;title:string;target:string;desktop:boolean;failed:boolean}
export function desktopCompletion(id:string,turn:number,reason:string,children:number,
  row?:Pick<DesktopReferenceRow,'subagent'|'title'>):HomeCompletion|undefined{
  if(!id||!Number.isSafeInteger(turn)||turn<0||reason==='aborted'||reason==='cancelled'||
    (reason==='completed'&&children>0)||row?.subagent)return;
  return {id:'desktop:'+id+':'+turn,title:row?.title||'',failed:reason!=='completed',desktop:true,target:id};
}
export function showCompletion(item:HomeCompletion,state:ShellState,visible:HomeCompletion|null):boolean{
  if(!state.ready||state.screen!=='chat'||state.linePages.length||visible?.id===item.id)return false;
  return item.desktop||item.target!==state.chat.id;
}
export function completionTitle(title:string):string{
  const first=title.split(/[\r\n]/).map(line=>line.trim()).find(Boolean)||'';
  return first.length>14?first.slice(0,14).replace(/[\ud800-\udbff]$/,'').trimEnd()+'…':first;
}
