// DesktopBridge.kt and DesktopSessionsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopReferenceRow} from './desktopReference';

export type SessionChange='pin'|'unpin'|'archive'|'unarchive'|'rename';

export function canChangeSession(row:DesktopReferenceRow|undefined,features:string[],action:SessionChange,title=''):boolean{
  if(!row||row.blank||row.subagent||!row.id)return false;
  if(action==='rename')return features.includes('titles')&&!!title.trim()&&title.trim()!==row.title;
  if(action==='pin'||action==='unpin')return features.includes('pin')&&!row.archived&&row.pinned!==(action==='pin');
  if(action==='archive'||action==='unarchive')return features.includes('archive')&&row.archived!==(action==='archive');
  return false;
}
