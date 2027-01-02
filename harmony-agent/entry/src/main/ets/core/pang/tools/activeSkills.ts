// Ported from agent/skill/SkillRuntime.kt @ bc97071, bundled Skills only.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { BuiltinExport,exportBuiltin } from './builtinExport';
import { ProfileStorage } from '../../profiles';

/** Only ids are writable. Instructions come exclusively from the packaged assets. */
export class ActiveSkills {
  private enabled:string[]=[];
  private revisions=new Map<string,number>();
  revision(id:string):number{return this.revisions.get(id)||0;}
  private applyEnabled(ids:string[]):void{
    for(const item of BUILTIN_SKILLS){
      if(this.enabled.includes(item.id)!==ids.includes(item.id))this.revisions.set(item.id,this.revision(item.id)+1);
    }
    this.enabled=ids;
  }
  private failed=false;
  get readFailed():boolean{return this.failed;}
  private removed:string[]=[];
  unavailable():string[]{return this.removed.slice();}
  private payload(enabled:string[],removed:string[]):string{
    return JSON.stringify(removed.length?{enabled,removed}:enabled);
  }
  private writes:Promise<void>=Promise.resolve();
  constructor(private storage:ProfileStorage,private encode?:(text:string)=>Uint8Array){}
  share(id:string):BuiltinExport{
    if(this.failed)throw Error('INVALID_SKILLS');
    if(!this.encode||this.removed.includes(id))throw Error('UNKNOWN_SKILL');
    return exportBuiltin(id,this.encode);
  }
  snapshot():string[]{return this.failed?[]:this.enabled.slice();}
  load():Promise<void>{
    const load=this.writes.then(async()=>{
      const raw=await this.storage.read();
      const doc=raw?JSON.parse(raw):[];
      // Existing Harmony versions store active IDs only. Also accept an
      // Android registry with explicit removed_builtin rows on recovery.
      const entries=doc&&typeof doc==='object'&&!Array.isArray(doc)&&!('enabled' in doc)&&!('removed' in doc)
        ?doc as Record<string,{source:string;installState:string;enabled:boolean}>:undefined;
      const known=BUILTIN_SKILLS.map(s=>s.id);
      if(entries&&!Object.keys(entries).every(id=>entries[id]&&typeof entries[id].enabled==='boolean'&&
        typeof entries[id].source==='string'&&typeof entries[id].installState==='string'))throw Error('INVALID_SKILLS');
      const disabled:unknown=entries?known.filter(id=>entries[id]?.source==='builtin'&&entries[id].installState==='removed_builtin')
        :Array.isArray(doc)?[]:doc?.removed;
      if(!Array.isArray(disabled)||disabled.some(id=>typeof id!=='string'))throw Error('INVALID_SKILLS');
      const removed=known.filter(id=>disabled.includes(id));
      const ids:unknown=entries?known.filter(id=>entries[id]?.source==='builtin'&&entries[id].enabled&&entries[id].installState==='installed')
        :Array.isArray(doc)?doc:doc?.enabled;
      if(!Array.isArray(ids)||!ids.every(id=>typeof id==='string'))throw Error('INVALID_SKILLS');
      const enabled=known.filter(id=>ids.includes(id)&&!removed.includes(id));
      // This document contains only bundled ids. A retired skill must not
      // silently become active if it ships again in a subsequent version.
      if(entries||enabled.length!==ids.length||disabled.length!==removed.length)await this.storage.write(this.payload(enabled,removed));
      this.applyEnabled(enabled);this.removed=removed;this.failed=false;
    });
    this.writes=load.catch(()=>{this.failed=true;});return load;
  }
  reinstall(id:string):Promise<void>{
    const write=this.writes.then(async()=>{
      if(this.failed)throw Error('INVALID_SKILLS');
      if(!this.removed.includes(id)||!BUILTIN_SKILLS.some(s=>s.id===id&&s.files.some(f=>f.path==='SKILL.md')))throw Error('UNKNOWN_SKILL');
      const enabled=BUILTIN_SKILLS.filter(s=>s.id===id||this.enabled.includes(s.id)).map(s=>s.id);
      const removed=this.removed.filter(key=>key!==id);
      await this.storage.write(this.payload(enabled,removed));
      this.applyEnabled(enabled);this.removed=removed;
    });
    this.writes=write.catch(()=>{});
    return write;
  }
  set(id:string,enabled:boolean):Promise<void>{
    const write=this.writes.then(async()=>{
      if(this.failed)throw Error('INVALID_SKILLS');
      if(this.removed.includes(id)||!BUILTIN_SKILLS.some(s=>s.id===id))throw Error('UNKNOWN_SKILL');
      const next=BUILTIN_SKILLS.filter(s=>s.id===id?enabled:this.enabled.includes(s.id)).map(s=>s.id);
      await this.storage.write(this.payload(next,this.removed));
      this.applyEnabled(next);
    });
    this.writes=write.catch(()=>{});
    return write;
  }
  guidance():string{
    // The previous selection may have been changed on disk. Wait for a successful reload.
    if(this.failed)return '';
    const sections:string[]=[];
    for(const skill of BUILTIN_SKILLS){
      if(!this.enabled.includes(skill.id))continue;
      const body=skill.files.find(file=>file.path==='SKILL.md')?.content.trim();
      if(body)sections.push('<skill id="'+skill.id+'">\n'+body+'\n</skill>');
    }
    return sections.join('\n\n');
  }
}
