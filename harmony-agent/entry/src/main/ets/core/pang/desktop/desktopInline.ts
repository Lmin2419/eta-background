// Ported from DesktopChatScreen.kt and DesktopInlineCards.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {DeskMessage} from './desktopClient';
import {list,str} from './desktopControls';

export interface DeskCommand {name:string;description:string;hint:string}
export function readCommands(raw:unknown):DeskCommand[]{
  const result:DeskCommand[]=[],seen=new Set<string>();
  for(const row of list(raw)){
    const name=str(row.name);
    if(!name||/[\s/\\]/.test(name)||seen.has(name))continue;
    result.push({name,description:str(row.description),hint:str(row.hint)});seen.add(name);
  }
  return result;
}
export function commandSuggestions(commands:DeskCommand[],text:string):DeskCommand[]{
  if(!text.startsWith('/')||/\s/.test(text))return [];
  const name=text.slice(1).toLowerCase();
  // DesktopChatScreen.kt renders six matches, the full host catalog is retained.
  return commands.filter(c=>c.name.toLowerCase().startsWith(name)).slice(0,6);
}
export function commandLine(commands:DeskCommand[],text:string):string{
  const line=text.trim();
  if(!line.startsWith('/')||line.startsWith('//'))return '';
  const name=line.slice(1).split(/\s/)[0].toLowerCase();
  return name&&(!commands.length||commands.some(c=>c.name.toLowerCase()===name))?line:'';
}
export function runningSince(rows:DeskMessage[]):number{
  for(let i=rows.length-1;i>=0;i--){
    const row=rows[i];
    if(row.kind==='turn_end')return 0;
    if(row.kind==='turn_start')return Math.max(0,row.trace?.time||0);
  }
  return 0;
}
export function failedPrompt(rows:DeskMessage[],seq:number):DeskMessage|undefined{
  let ended=false;
  for(let i=rows.length-1;i>=0;i--){
    const row=rows[i];
    if(row.kind==='trigger'||!ended&&(row.kind==='turn_start'||row.kind==='user'))return;
    if(row.kind==='turn_end'){
      if(ended||row.seq!==seq||!row.failure)return;
      ended=true;
    }
    if(ended&&row.kind==='user')return row;
  }
  return;
}
