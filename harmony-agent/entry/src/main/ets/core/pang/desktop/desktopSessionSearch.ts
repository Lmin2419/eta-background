// DesktopSessionsScreen.kt @ bc970716: title search is local and immediate.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopReferenceRow} from './desktopReference';

export interface DesktopSearchState {
  pending:boolean;
  failed:boolean;
  hits:DesktopReferenceRow[];
}

export class DesktopSessionSearch {
  private version=0;
  private timer?:ReturnType<typeof setTimeout>;
  clear():void{
    clearTimeout(this.timer);
    this.version++;
  }
  run(text:string,online:boolean,read:(query:string)=>Promise<DesktopReferenceRow[]|null>,
    publish:(state:DesktopSearchState)=>void):void{
    this.clear();
    const query=text.trim(),version=this.version;
    const pending=online&&query.length>=2;
    publish({pending,failed:false,hits:[]});
    if(!pending)return;
    this.timer=setTimeout(async()=>{
      let rows:DesktopReferenceRow[]|null=null;
      try{rows=await read(query);}catch(_){/* Show a local retry without exposing the failed request. */}
      if(version===this.version)publish({pending:false,failed:rows===null,hits:rows||[]});
    },400);
  }
}

export function mergeSessionHits(rows:DesktopReferenceRow[],titles:DesktopReferenceRow[],hits:DesktopReferenceRow[]):DesktopReferenceRow[]{
  // A result may arrive just after a list update. Keep current unread and
  // activity flags and never resurrect a removed or hidden conversation.
  const matches=new Map(titles.map(row=>[row.id,row.title] as const));
  for(const hit of hits)matches.set(hit.id,hit.title);
  return rows.filter(row=>!row.subagent&&!row.blank&&matches.has(row.id))
    .map(row=>({...row,title:matches.get(row.id)||row.title}))
    .sort((a,b)=>b.updatedAt-a.updatedAt);
}
