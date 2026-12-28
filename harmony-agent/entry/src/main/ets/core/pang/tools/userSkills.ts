// Single user-selected Android Skill archive. No extraction, background fetch, or script execution.
import { visitZipMembers } from '../../eta/skills/skillZip';
import { validSkillId,SKILL_LIMITS } from '../../eta/skills/skillTypes';
import { parseSkillText,validateSkillText } from '../../eta/skills/skillParser';
import { referenceNames,skillResourcePath } from '../../eta/skills/skillResourceReader';
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { ProfileStorage } from '../../profiles';

export interface ImportedSkill {id:string;name:string;description:string;instructions:string;active:boolean;loadedReferences?:string[];}
export interface SkillInput {decode(bytes:Uint8Array):string;inflateRaw(bytes:Uint8Array,size:number):Promise<Uint8Array>;}
export async function readSkill(bytes:Uint8Array,codec:SkillInput):Promise<ImportedSkill>{
  const found:ImportedSkill[]=[],paths:string[]=[];
  let base='';
  await visitZipMembers(bytes,b=>codec.decode(b),(b,size)=>codec.inflateRaw(b,size),SKILL_LIMITS,()=>false,async()=>{},async(path,folder,data)=>{
    if(folder)return;
    paths.push(path);
    if(path.split('/').pop()!=='SKILL.md')return;
    if(data.length>SKILL_LIMITS.maxSkillFileBytes||found.length)throw Error('INVALID_SKILL_PACKAGE');
    const raw=codec.decode(data).replace(/\r\n/g,'\n'),parsed=parseSkillText(raw);
    const {name,description}=validateSkillText(raw),id=name;
    base=path.slice(0,-'SKILL.md'.length);
    if(!parsed.body||BUILTIN_SKILLS.some(s=>s.id===id))throw Error('INVALID_SKILL');
    found.push({id,name,description,instructions:parsed.body,active:false});
  });
  if(found.length!==1)throw Error('INVALID_SKILL_PACKAGE');
  const references=referenceNames(paths,base);
  if(references.length)found[0].loadedReferences=references;
  return found[0];
}
export class UserSkills {
  private current:ImportedSkill[]=[];
  private busy=false;
  constructor(private storage:ProfileStorage,readonly pick:()=>Promise<ImportedSkill|null>){}
  async load():Promise<void>{
    const raw=await this.storage.read();if(!raw)return;
    const items=JSON.parse(raw) as ImportedSkill[];
    if(!Array.isArray(items)||!items.every(i=>validSkillId(i.id)&&!BUILTIN_SKILLS.some(b=>b.id===i.id)&&
      (i.loadedReferences===undefined||Array.isArray(i.loadedReferences)&&i.loadedReferences.length<=512&&
        i.loadedReferences.every((path:string)=>typeof path==='string'&&path.startsWith('references/')&&path===skillResourcePath(path)))&&
      typeof i.active==='boolean'&&typeof i.name==='string'&&typeof i.description==='string'&&typeof i.instructions==='string'))throw Error('INVALID_SKILLS');
    this.current=items;
  }
  list():ImportedSkill[]{return this.current.map(row=>row.loadedReferences?{...row,loadedReferences:row.loadedReferences.slice()}:{...row});}
  guidance():string{return this.current.filter(i=>i.active).map(i=>'<skill id="'+i.id+'">\n'+i.instructions+'\n</skill>').join('\n\n');}
  async change(id:string,value:ImportedSkill|boolean|null):Promise<void>{
    if(this.busy||!validSkillId(id)||BUILTIN_SKILLS.some(b=>b.id===id))throw Error('INVALID_SKILL');
    if(value&&typeof value==='object'&&value.id!==id)throw Error('MISMATCH');
    this.busy=true;
    try{
      const items=this.list();
      const at=items.findIndex(i=>i.id===id);
      if(typeof value==='boolean'){
        if(at<0)throw Error('NO_SKILL');
        items[at].active=value;
      }else{
        if(at>=0)items.splice(at,1);
        if(value)items.push({...value,active:false});
      }
      const raw=JSON.stringify(items);
      await this.storage.write(raw);this.current=items;
    }finally{this.busy=false;}
  }
}
