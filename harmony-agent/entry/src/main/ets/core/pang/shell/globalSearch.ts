// Ported from ui/app/hub/GlobalSearch.kt and ui/components/ChatCommandPanel.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { CatalogResult } from '../../eta/presentation/localArtifactCatalog';
import { SavedTasks } from '../tasks/savedTasks';
import { ActiveSkills } from '../tools/activeSkills';
import { UserSkills } from '../tools/userSkills';

export type SearchKind='chat'|'task'|'skill'|'creation';
export interface GlobalRow { kind:SearchKind; id:string; name:string; revision:number }
export interface GlobalMatches {
  tasks:GlobalRow[]; skills:GlobalRow[]; creations:GlobalRow[]; failedTasks:boolean; failedCreations:boolean;
}
export interface SearchReturn { query:string; key:string; expanded:string[]; offset:number; atEnd?:boolean; rowTop?:number }
export interface SearchSources { savedTasks?:SavedTasks; activeSkills?:ActiveSkills; userSkills?:UserSkills }
export function emptyMatches():GlobalMatches{
  return {tasks:[],skills:[],creations:[],failedTasks:false,failedCreations:false};
}
export function globalKey(row:GlobalRow):string{return row.kind+'-'+row.id;}
function rank(name:string,term:string):number{
  const label=name.toLowerCase();
  if(label===term)return 0;
  if(label.startsWith(term))return 1;
  if(label.includes(term))return 2;
  let at=0;
  for(const ch of term){
    const next=label.indexOf(ch,at);
    if(next===-1)return 4;
    at=next+ch.length;
  }
  return 3;
}
export function matchingCommands(items:GlobalRow[],query:string):GlobalRow[]{
  const term=query.trim().toLowerCase();
  if(!term)return [];
  const exact:GlobalRow[]=[],prefix:GlobalRow[]=[],contains:GlobalRow[]=[],sparse:GlobalRow[]=[];
  const scores=[exact,prefix,contains,sparse];
  for(const item of items){
    const score=rank(item.name,term);
    if(score<4)scores[score].push(item);
  }
  return exact.concat(prefix,contains,sparse);
}
// Only metadata leaves the repositories. A draft is resolved at tap time.
export function searchCommands(ports:SearchSources,query:string):GlobalMatches{
  const matches=emptyMatches();
  if(!query.trim())return matches;
  const saved=ports.savedTasks?.snapshot();
  matches.failedTasks=!!saved?.failed;
  if(saved?.loaded&&!saved.failed){
    matches.tasks=matchingCommands(saved.items.map((task):GlobalRow=>({
      id:task.id,kind:'task',name:task.name,revision:task.revision
    })),query);
  }
  const enabled=ports.activeSkills?.snapshot()??[];
  const skills:GlobalRow[]=[];
  for(const item of BUILTIN_SKILLS){
    if(enabled.includes(item.id))skills.push({id:item.id,kind:'skill',name:item.name,revision:0});
  }
  for(const entry of ports.userSkills?.list()??[]){
    if(entry.active)skills.push({id:entry.id,kind:'skill',name:entry.name,revision:ports.userSkills?.version??0});
  }
  matches.skills=matchingCommands(skills,query);
  return matches;
}
export function matchingCreations(catalog:CatalogResult,query:string):GlobalRow[]{
  const term=query.trim().toLowerCase();
  if(!term)return [];
  return catalog.entries.filter(row=>row.title.toLowerCase().includes(term))
    .map((row):GlobalRow=>({kind:'creation',id:row.id,name:row.title,revision:row.time}));
}
export function resolveSearchCommand(ports:SearchSources,row:GlobalRow,query:string,skillText:(name:string)=>string):string{
  const fresh=searchCommands(ports,query);
  const found=(row.kind==='skill'?fresh.skills:fresh.tasks).find(it=>it.id===row.id&&it.kind===row.kind&&it.name===row.name&&it.revision===row.revision);
  if(!found)return '';
  if(row.kind==='skill')return skillText(found.name);
  const task=ports.savedTasks?.snapshot().items.find(it=>it.id===found.id&&it.revision===found.revision);
  return task?.instruction??'';
}

// SettingsSearch.kt keeps the opened result at its former position even
// when late chat matches have shifted the rest of the list.
export function restoredSearchOffset(saved:SearchReturn,top?:number):number{
  const fallback=Number.isFinite(saved.offset)?Math.max(0,saved.offset):0;
  if(typeof saved.rowTop!=='number'||!Number.isFinite(saved.rowTop)||typeof top!=='number'||!Number.isFinite(top))return fallback;
  return Math.max(0,fallback+top-saved.rowTop);
}
