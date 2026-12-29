// Ported from ui/components/ChatCommandPanel.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../foundation/controller';
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';

export type ChatCommandKind='Task'|'Skill'|'Character';
export interface ChatCommand {kind:ChatCommandKind;id:string;name:string;draft:string;key:string;}
interface Named {id:string;name:string}
function entry(kind:ChatCommandKind,item:Named,draft=''):ChatCommand{
  return {kind,id:item.id,name:item.name,draft,key:kind+'/'+item.id};
}
export async function chatCommands(owner:FoundationController):Promise<ChatCommand[]>{
  const {localRoles,savedTasks,activeSkills,userSkills}=owner.ports;
  const roles=await localRoles?.list().catch(()=>[])||[];
  const enabled=new Set(activeSkills?.snapshot()||[]);
  const skills=BUILTIN_SKILLS.filter(skill=>enabled.has(skill.id)).map(skill=>entry('Skill',skill));
  for(const skill of userSkills?.list()||[])if(skill.active)skills.push(entry('Skill',skill));
  const groups=[(savedTasks?.snapshot().items||[]).map(item=>entry('Task',item,item.instruction)),skills,
    roles.map(role=>entry('Character',role))];
  return groups.filter(g=>g.length>0).map(g=>g[0]).concat(...groups.map(g=>g.slice(1)));
}
export function commandQuery(text:string):string|null{
  if(text.length<1||text.length>100||!text.startsWith('/'))return null;
  const query=text.slice(1);
  return /^\s|[\/\\\r\n\t]/u.test(query)?null:query;
}
export function matchingCommands(entries:ChatCommand[],query:string):ChatCommand[]{
  if(!query)return entries;
  const needle=query.toLowerCase().trimEnd();
  const rank=(label:string):number=>{
    const name=label.toLowerCase();
    if(name===needle)return 0;
    if(name.startsWith(needle))return 1;
    if(name.includes(needle))return 2;
    let offset=0;
    for(const ch of needle){
      const pos=name.indexOf(ch,offset);
      if(pos===-1)return 4;
      offset=pos+ch.length;
    }
    return 3;
  };
  return entries.map(item=>({item,rank:rank(item.name)})).filter(e=>e.rank<4)
    .sort((a,b)=>a.rank-b.rank).map(e=>e.item);
}
export function commandDraft(item:ChatCommand,skillTemplate:string):string|null{
  if(item.kind==='Character')return null;
  return item.kind==='Task'?item.draft:skillTemplate.replace(/%(?:1\$)?s/,()=>item.name);
}
