// Android reference: ui/screens/skills/AgentSkillsScreen.kt and SkillSwitchRow.kt
// bc97071646536047e93e2c1f2ca8a19f68e89816. Metadata only; no skill body, path or operation.
import {validSkillId} from '../../eta/skills/skillTypes';
export interface SkillDirectoryEntry {
  id:string; name:string; description:string; source:string; installed:boolean;
}
export interface SkillDirectoryItem {id:string;name:string;description:string;}
export interface SkillDirectoryGroups {builtin:SkillDirectoryItem[];user:SkillDirectoryItem[];removed:SkillDirectoryItem[];}

/** An authoritative, already-read metadata snapshot is required. Unknown, malformed
 * or duplicate records cannot be presented as an empty/installed directory. No caller
 * paths, package bytes, reference/script contents, enable flags or execution callbacks. */
export function projectSkillDirectory(snapshot:SkillDirectoryEntry[]|null):SkillDirectoryGroups|null {
  if(!Array.isArray(snapshot)||snapshot.length>500)return null;
  const result:SkillDirectoryGroups={builtin:[],user:[],removed:[]};const ids=new Set<string>();
  for(const entry of snapshot){
    if(!entry||typeof entry.id!=='string'||!validSkillId(entry.id)||ids.has(entry.id)||
      typeof entry.name!=='string'||!entry.name.trim()||entry.name.length>256||typeof entry.description!=='string'||entry.description.length>4096||
      typeof entry.installed!=='boolean'||(entry.source!=='builtin'&&entry.source!=='user'))return null;
    ids.add(entry.id);
    const item:SkillDirectoryItem={id:entry.id,name:entry.name,description:entry.description};
    if(!entry.installed)result.removed.push(item);
    else if(entry.source==='builtin')result.builtin.push(item);
    else result.user.push(item);
  }
  return result;
}
