// Ported from agent/skill/SkillRuntime.kt @ bc97071, bundled Skills only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { ProfileStorage } from '../../profiles';

/** Only ids are writable. Instructions come exclusively from the packaged assets. */
export class ActiveSkills {
  private enabled:string[]=[];
  private writes:Promise<void>=Promise.resolve();
  constructor(private storage:ProfileStorage){}
  snapshot():string[]{return this.enabled.slice();}
  load():Promise<void>{
    const load=this.writes.then(async()=>{
      const raw=await this.storage.read();
      const ids:unknown=raw?JSON.parse(raw):[];
      if(!Array.isArray(ids)||!ids.every(id=>typeof id==='string'))throw Error('INVALID_SKILLS');
      this.enabled=BUILTIN_SKILLS.filter(s=>ids.includes(s.id)).map(s=>s.id);
      // This document contains only bundled ids. A retired skill must not
      // silently become active if it ships again in a subsequent version.
      if(this.enabled.length!==ids.length)await this.storage.write(JSON.stringify(this.enabled));
    });
    this.writes=load.catch(()=>{});return load;
  }
  set(id:string,enabled:boolean):Promise<void>{
    const write=this.writes.then(async()=>{
      if(!BUILTIN_SKILLS.some(s=>s.id===id))throw Error('UNKNOWN_SKILL');
      const next=BUILTIN_SKILLS.filter(s=>s.id===id?enabled:this.enabled.includes(s.id)).map(s=>s.id);
      await this.storage.write(JSON.stringify(next));
      this.enabled=next;
    });
    this.writes=write.catch(()=>{});
    return write;
  }
  guidance():string{
    const sections:string[]=[];
    for(const skill of BUILTIN_SKILLS){
      if(!this.enabled.includes(skill.id))continue;
      const body=skill.files.find(file=>file.path==='SKILL.md')?.content.trim();
      if(body)sections.push('<skill id="'+skill.id+'">\n'+body+'\n</skill>');
    }
    return sections.join('\n\n');
  }
}
