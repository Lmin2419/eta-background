// Ported from DesktopLinkSettingsSections.kt and DesktopBridgeProtocol.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskFrame,object,str } from './desktopControls';
import { DesktopReferenceRow } from './desktopReference';
import { DesktopLinkPrefs, DesktopNoticeKind } from './desktopReminders';
import { redact } from '../../diagnostics';

export type LinkOption='enabled'|'showStatus'|'quiet'|'sound'|'all'|DesktopNoticeKind;
export type LinkResult='saved'|'permission'|'storage'|'service';
export function changeLinkSetting(prefs:DesktopLinkPrefs,option:LinkOption,on:boolean):DesktopLinkPrefs{
  switch(option){
    case 'enabled':return {...prefs,enabled:on};
    case 'showStatus':return {...prefs,showStatus:on};
    case 'quiet':return {...prefs,quiet:on};
    case 'sound':return {...prefs,sound:on};
    case 'all':return {...prefs,all:on};
    case 'approval':return {...prefs,approval:on};
    case 'question':return {...prefs,question:on};
    case 'completed':return {...prefs,completed:on};
    case 'error':return {...prefs,error:on};
  }
}
export interface DeskTunnel {state:string;message:string;}
export interface DesktopServer {
  version:string;runtime:string;dshVersion:string;api?:string[];tunnel?:DeskTunnel;
}
export interface SessionTotals {visible:number;archived:number;blank:number;}
export function desktopServer(frame:DeskFrame):DesktopServer{
  const dsh=object(frame.dsh);
  return {version:redact(str(frame.version)),runtime:str(frame.runtime),dshVersion:redact(str(dsh.version)),
    api:Array.isArray(dsh.api)?dsh.api.map(str).filter(Boolean):undefined,tunnel:desktopTunnel(object(frame.tunnel))};
}
export function desktopTunnel(frame:DeskFrame):DeskTunnel|undefined{
  const state=str(frame.state);
  if(!state)return undefined;
  return {state,message:redact(str(frame.message)||state)};
}
export function sessionTotals(rows:DesktopReferenceRow[]):SessionTotals{
  const result:SessionTotals={visible:0,archived:0,blank:0};
  for(const row of rows){
    if(!row.archived&&!row.blank&&!row.subagent)result.visible++;
    if(row.archived)result.archived++;
    if(row.blank)result.blank++;
  }
  return result;
}
