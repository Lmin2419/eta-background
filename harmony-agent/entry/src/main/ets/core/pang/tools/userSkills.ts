// Reviewed Skill documents and text references only. No file extraction or script execution.
import { visitZipMembers } from '../../eta/skills/skillZip';
import { validSkillId,SKILL_LIMITS } from '../../eta/skills/skillTypes';
import { parseSkillText,validateSkillText } from '../../eta/skills/skillParser';
import { referenceNames,skillResourcePath } from '../../eta/skills/skillResourceReader';
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { ProfileStorage } from '../../profiles';

export interface SkillReference {path:string;content:string;}
export interface ImportedSkill {id:string;name:string;description:string;instructions:string;active:boolean;loadedReferences?:string[];references?:SkillReference[];}
export interface SkillInput {decode(bytes:Uint8Array):string;inflateRaw(bytes:Uint8Array,size:number):Promise<Uint8Array>;}
function validReferenceText(text:string):boolean{
  return typeof text==='string'&&!/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/.test(text)&&utf8Size(text)<=SKILL_LIMITS.maxSkillFileBytes;
}
function clone(item:ImportedSkill):ImportedSkill{
  const copy={...item};
  if(item.loadedReferences)copy.loadedReferences=item.loadedReferences.slice();
  if(item.references)copy.references=item.references.map(ref=>({...ref}));
  return copy;
}
function validReferences(item:ImportedSkill):boolean{
  if(item.loadedReferences!==undefined&&(!Array.isArray(item.loadedReferences)||item.loadedReferences.length>512||
    !item.loadedReferences.every(path=>typeof path==='string'&&path.startsWith('references/')&&path===skillResourcePath(path))))return false;
  if(item.references===undefined)return true;
  return Array.isArray(item.references)&&new Set(item.references.map(ref=>ref.path)).size===item.references.length&&
    item.references.every(ref=>item.loadedReferences?.includes(ref.path)&&validReferenceText(ref.content));
}
// Non-interactive callers get names only. The review UI shows all selected reference
// texts before allowing them to be saved, and never injects them into guidance.
export async function readSkill(bytes:Uint8Array,codec:SkillInput,reviewReferences=false):Promise<ImportedSkill>{
  const selected=await readSelectedSkills(bytes,codec,undefined,reviewReferences,()=>false);
  return selected[0];
}

export async function readSelectedSkills(bytes:Uint8Array,codec:SkillInput,roots:string[]|undefined,
  reviewReferences:boolean,cancelled:()=>boolean):Promise<ImportedSkill[]>{
  const found=new Map<string,ImportedSkill>(),paths:string[]=[],texts=new Map<string,string>();
  const selected=roots?.map(root=>skillResourcePath(root)+'/');
  await visitZipMembers(bytes,b=>codec.decode(b),(b,size)=>codec.inflateRaw(b,size),SKILL_LIMITS,cancelled,async()=>{},async(path,folder,data)=>{
    if(folder)return;
    if(selected&&!selected.some(root=>path===root+'SKILL.md'||path.startsWith(root+'references/')))return;
    paths.push(path);
    if(reviewReferences&&/(^|\/)references\//.test(path)&&data.length<=SKILL_LIMITS.maxSkillFileBytes){
      try{
        const text=codec.decode(data);
        if(validReferenceText(text))texts.set(path,text);
      }catch{/* Do not expose binary references to chat. */}
    }
    if(path.split('/').pop()!=='SKILL.md')return;
    const base=path.slice(0,-'SKILL.md'.length);
    if(selected&&!selected.includes(base))return;
    if(data.length>SKILL_LIMITS.maxSkillFileBytes||!selected&&found.size)throw Error('INVALID_SKILL_PACKAGE');
    const raw=codec.decode(data).replace(/\r\n/g,'\n'),parsed=parseSkillText(raw);
    const {name,description}=validateSkillText(raw),id=name;
    if(!parsed.body||BUILTIN_SKILLS.some(s=>s.id===id))throw Error('INVALID_SKILL');
    found.set(base,{id,name,description,instructions:parsed.body,active:false});
  });
  if(!found.size||found.size!==(selected?.length??1))throw Error('INVALID_SKILL_PACKAGE');
  const items=(selected||Array.from(found.keys())).map(base=>{
    const item=found.get(base)!;
    const references=referenceNames(paths,base);
    if(references.length)item.loadedReferences=references;
    const reviewed=references.filter(path=>texts.has(base+path)).map(path=>({path,content:texts.get(base+path)!}));
    if(reviewed.length)item.references=reviewed;
    return item;
  });
  if(new Set(items.map(item=>item.id)).size!==items.length)throw Error('DUPLICATE_SKILL_ID');
  return items;
}
export class UserSkills {
  private current:ImportedSkill[]=[];
  private busy=false;
  private generation=0;
  get version():number{return this.generation;}
  constructor(private storage:ProfileStorage,readonly pick:()=>Promise<ImportedSkill|null>){}
  async load():Promise<void>{
    const raw=await this.storage.read();if(!raw)return;
    const items=JSON.parse(raw) as ImportedSkill[];
    if(!Array.isArray(items)||!items.every(i=>validSkillId(i.id)&&!BUILTIN_SKILLS.some(b=>b.id===i.id)&&
      validReferences(i)&&
      typeof i.active==='boolean'&&typeof i.name==='string'&&typeof i.description==='string'&&typeof i.instructions==='string'))throw Error('INVALID_SKILLS');
    this.current=items;this.generation++;
  }
  list():ImportedSkill[]{return this.current.map(clone);}
  guidance():string{return this.current.filter(i=>i.active).map(i=>'<skill id="'+i.id+'">\n'+i.instructions+'\n</skill>').join('\n\n');}
  async installReviewed(items:ImportedSkill[],version:number,replaceId?:string):Promise<void>{
    if(this.busy||version!==this.generation)throw Error('SKILL_CHANGED');
    if(!items.length||new Set(items.map(item=>item.id)).size!==items.length||items.some(item=>
      !validSkillId(item.id)||item.id!==item.name||!validReferences(item)||BUILTIN_SKILLS.some(b=>b.id===item.id)))throw Error('INVALID_SKILL');
    const conflicts=items.filter(item=>this.current.some(row=>row.id===item.id));
    if(replaceId?(items.length!==1||conflicts[0]?.id!==replaceId):conflicts.length>0)throw Error('SKILL_CONFLICT');
    this.busy=true;
    try{
      const next=this.current.filter(row=>row.id!==replaceId).concat(items.map(item=>({...clone(item),active:false})));
      await this.storage.write(JSON.stringify(next));this.current=next;this.generation++;
    }finally{this.busy=false;}
  }
  async change(id:string,value:ImportedSkill|boolean|null):Promise<void>{
    if(this.busy||!validSkillId(id)||BUILTIN_SKILLS.some(b=>b.id===id))throw Error('INVALID_SKILL');
    if(value&&typeof value==='object'&&(value.id!==id||!validReferences(value)))throw Error('MISMATCH');
    this.busy=true;
    try{
      const items=this.list();
      const at=items.findIndex(i=>i.id===id);
      if(typeof value==='boolean'){
        if(at<0)throw Error('NO_SKILL');
        items[at].active=value;
      }else{
        if(at>=0)items.splice(at,1);
        if(value)items.push({...clone(value),active:false});
      }
      const raw=JSON.stringify(items);
      await this.storage.write(raw);this.current=items;this.generation++;
    }finally{this.busy=false;}
  }
}
