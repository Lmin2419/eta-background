// Reviewed Skill documents and text references only. No file extraction or script execution.
import {keepSkillZip,restoreSkillZip} from '../../eta/skills/skillArchive';
import { readSkillLink, skillLink } from '../../eta/skills/skillTransfer';
import { visitZipMembers } from '../../eta/skills/skillZip';
import { validSkillId,SKILL_LIMITS } from '../../eta/skills/skillTypes';
import { parseSkillText,validateSkillText } from '../../eta/skills/skillParser';
import { referenceNames,skillResourcePath } from '../../eta/skills/skillResourceReader';
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { ProfileStorage } from '../../profiles';

export interface SkillReference {path:string;content:string;}
export interface ImportedSkill {readable?:boolean;id:string;name:string;description:string;instructions:string;active:boolean;loadedReferences?:string[];references?:SkillReference[];transferLink?:string;archiveParts?:string[];assetPaths?:string[];}
export interface SkillInput {decode(bytes:Uint8Array):string;inflateRaw(bytes:Uint8Array,size:number):Promise<Uint8Array>;}
function validReferenceText(text:string):boolean{
  return typeof text==='string'&&!/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/.test(text)&&utf8Size(text)<=SKILL_LIMITS.maxSkillFileBytes;
}
function clone(item:ImportedSkill):ImportedSkill{
  const copy={...item};
  if(item.archiveParts)copy.archiveParts=item.archiveParts.slice();
  if(item.assetPaths)copy.assetPaths=item.assetPaths.slice();
  if(item.loadedReferences)copy.loadedReferences=item.loadedReferences.slice();
  if(item.references)copy.references=item.references.map(ref=>({...ref}));
  return copy;
}
// A registry row is the installed SKILL.md on Harmony. Keep the original in
// storage until the user explicitly removes or replaces the damaged skill.
function readableSkill(item:ImportedSkill):boolean{
  try{
    return item.readable!==false&&typeof item.active==='boolean'&&typeof item.name==='string'&&!!item.name.trim()&&
      typeof item.description==='string'&&!!item.description.trim()&&typeof item.instructions==='string'&&
      !!item.instructions.trim()&&utf8Size(item.instructions)<=SKILL_LIMITS.maxSkillFileBytes&&validReferences(item);
  }catch(_){return false;}
}
function validReferences(item:ImportedSkill):boolean{
  if(item.transferLink!==undefined&&!readSkillLink(item.transferLink))return false;
  if(item.archiveParts!==undefined){
    if(item.transferLink!==undefined)return false;
    try{if(restoreSkillZip(item.archiveParts).length===0)return false;}catch(_){return false;}
  }
  if(item.assetPaths!==undefined&&(!(item.transferLink||item.archiveParts)||!Array.isArray(item.assetPaths)||
    !item.assetPaths.every(path=>typeof path==='string'&&path.startsWith('assets/')&&path===skillResourcePath(path))))return false;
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

// Review the bytes embedded in the selected link, never a network response
// or an independently resolved file. Keep the review separate from install.
export async function reviewSkillLink(value:string,codec:SkillInput):Promise<ImportedSkill>{
  const link=value.trim(),bytes=readSkillLink(link);
  if(!bytes)throw Error('INVALID_SKILL_LINK');
  const item=await readSkill(bytes,codec,true);
  if(item.transferLink!==link)throw Error('UNREVIEWED_SKILL_FILES');
  return item;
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
    if(data.length>SKILL_LIMITS.maxSkillFileBytes)throw Error('ENTRY_TOO_LARGE');
    if(!selected&&found.size)throw Error('MULTIPLE_SKILLS_FOUND');
    const raw=codec.decode(data).replace(/\r\n/g,'\n'),parsed=parseSkillText(raw);
    const {name,description}=validateSkillText(raw),id=name;
    if(BUILTIN_SKILLS.some(s=>s.id===id))throw Error('BUILTIN_CONFLICT');
    if(!parsed.body)throw Error('INVALID_SKILL');
    found.set(base,{id,name,description,instructions:parsed.body,active:false});
  });
  if(!found.size)throw Error('NO_SKILL_FOUND');
  if(found.size!==(selected?.length??1))throw Error('INVALID_SKILL_PACKAGE');
  const items=(selected||Array.from(found.keys())).map(base=>{
    const item=found.get(base)!;
    const references=referenceNames(paths,base);
    if(references.length)item.loadedReferences=references;
    const reviewed=references.filter(path=>texts.has(base+path)).map(path=>({path,content:texts.get(base+path)!}));
    if(reviewed.length)item.references=reviewed;
    // Preserve transferable single-skill archives only when every member
    // belongs to this review. Assets remain opaque and are never extracted,
    // passed to chat or executed. Repository installs never carry other files.
    if(!selected&&reviewReferences){
      const link=skillLink(bytes);
      const assets=paths.filter(path=>path.startsWith(base+'assets/')).map(path=>path.slice(base.length));
      const listed=new Set([base+'SKILL.md',...reviewed.map(ref=>base+ref.path),...assets.map(path=>base+path)]);
      if(paths.every(path=>listed.has(path))){
        if(link)item.transferLink=link;else item.archiveParts=keepSkillZip(bytes);
        if(assets.length)item.assetPaths=assets;
      }
    }
    return item;
  });
  if(new Set(items.map(item=>item.id)).size!==items.length)throw Error('DUPLICATE_SKILL_ID');
  return items;
}
// Re-open what will actually be sent and compare every reviewed field.
// A renamed/changed document or a ZIP with unreviewed files must fail closed.
export async function skillShareZip(item:ImportedSkill,codec:SkillInput):Promise<Uint8Array>{
  if(item.readable===false)throw Error('INVALID_SKILL');
  const bytes=item.archiveParts?restoreSkillZip(item.archiveParts):readSkillLink(item.transferLink??'');
  if(!bytes)throw Error('INVALID_ARCHIVE');
  const checked=await readSkill(bytes,codec,true);
  if(!(checked.transferLink||checked.archiveParts)||checked.id!==item.id||checked.name!==item.name||
    checked.instructions!==item.instructions||checked.description!==item.description||
    checked.transferLink!==item.transferLink||JSON.stringify(checked.references)!==JSON.stringify(item.references)||
    JSON.stringify(checked.loadedReferences)!==JSON.stringify(item.loadedReferences)||
    JSON.stringify(checked.assetPaths)!==JSON.stringify(item.assetPaths))throw Error('SKILL_CHANGED');
  return bytes;
}
export class UserSkills {
  private current:ImportedSkill[]=[];
  private unreadable=new Set<string>();
  private revisions=new Map<string,number>();
  revision(id:string):number{return this.revisions.get(id)||0;}
  private update(items:ImportedSkill[],changed:string[]):void{
    this.generation++;
    for(const id of changed){
      this.unreadable.delete(id);
      this.revisions.set(id,this.generation);
    }
    this.current=items;
  }
  private busy=false;
  private blocked=false;
  get unavailable():boolean{return this.blocked;}
  private generation=0;
  get version():number{return this.generation;}
  constructor(private storage:ProfileStorage,readonly pick:()=>Promise<ImportedSkill|null>,
    readonly record:(stage:string)=>void=()=>{},private recovery?:ProfileStorage){}
  private async save(raw:string):Promise<void>{
    // The RDB normally rolls back the whole registry. Only keep a recovery
    // record when even a read-back cannot establish that the old list survived.
    try{await this.storage.write(raw);return;}
    catch(error){
      if(!this.recovery)throw error;
      const original=JSON.stringify(this.current);
      let unchanged=false;
      try{
        const value=await this.storage.read();
        unchanged=(value||'[]')===original;
      }catch(_){this.record('skill rollback read');}
      if(unchanged)throw error;
      this.blocked=true;
      try{
        await this.recovery.write(original);
        if(await this.recovery.read()!==original)throw Error('VERIFY');
      }catch(_){this.record('skill rollback backup');throw Error('INVALID_SKILLS');}
      throw Error('SKILL_RECOVERY_REQUIRED');
    }
  }
  async load():Promise<void>{
    if(this.busy)throw Error('SKILL_CHANGED');
    this.busy=true;
    try{
      await this.readRegistry();this.blocked=false;
    }catch(error){this.blocked=true;throw error;}
    finally{this.busy=false;}
  }
  private async readRegistry():Promise<void>{
    const pending=await this.recovery?.read();
    const raw=pending||await this.storage.read();
    const items=JSON.parse(raw||'[]') as ImportedSkill[];
    if(!Array.isArray(items)||new Set(items.map(i=>i?.id)).size!==items.length||!items.every(i=>i&&typeof i.id==='string'&&
      validSkillId(i.id)&&!BUILTIN_SKILLS.some(b=>b.id===i.id)))throw Error('INVALID_SKILLS');
    const unreadable=new Set<string>();
    for(const item of items)if(!readableSkill(item))unreadable.add(item.id);
    if(pending&&this.recovery){
      await this.storage.write(pending);
      if(await this.storage.read()!==pending)throw Error('SKILL_RECOVERY_REQUIRED');
      await this.recovery.write('');
      if(await this.recovery.read())throw Error('SKILL_RECOVERY_REQUIRED');
    }
    const before=new Map<string,ImportedSkill>();
    for(const item of this.current)before.set(item.id,item);
    const changed:string[]=[];
    for(const item of items){
      if(JSON.stringify(before.get(item.id))!==JSON.stringify(item))changed.push(item.id);
      before.delete(item.id);
    }
    this.update(items,changed.concat(Array.from(before.keys())));
    this.unreadable=unreadable;
  }
  list():ImportedSkill[]{
    return this.current.map((item):ImportedSkill=>this.unreadable.has(item.id)?
      {id:item.id,name:item.id,active:false,readable:false,description:'',instructions:''}:clone(item));
  }
  guidance():string{return this.blocked?'':this.current.filter(i=>i.active&&!this.unreadable.has(i.id)).map(i=>'<skill id="'+i.id+'">\n'+i.instructions+'\n</skill>').join('\n\n');}
  async installReviewed(items:ImportedSkill[],version:number,replaceId?:string,enableAfterReview=false):Promise<void>{
    if(this.blocked)throw Error('INVALID_SKILLS');
    if(this.busy||version!==this.generation)throw Error('SKILL_CHANGED');
    if(!items.length||new Set(items.map(item=>item.id)).size!==items.length||items.some(item=>
      !validSkillId(item.id)||item.id!==item.name||!readableSkill(item)||BUILTIN_SKILLS.some(b=>b.id===item.id)))throw Error('INVALID_SKILL');
    const conflicts=items.filter(item=>this.current.some(row=>row.id===item.id));
    if(replaceId?(items.length!==1||conflicts[0]?.id!==replaceId):conflicts.length>0)throw Error('SKILL_CONFLICT');
    this.busy=true;
    try{
      const next=this.current.filter(row=>row.id!==replaceId).concat(items.map(item=>({...clone(item),active:enableAfterReview})));
      await this.save(JSON.stringify(next));this.update(next,items.map(item=>item.id));
    }finally{this.busy=false;}
  }
  async change(id:string,value:ImportedSkill|boolean|null):Promise<void>{
    if(this.blocked)throw Error('INVALID_SKILLS');
    if(this.busy||!validSkillId(id)||BUILTIN_SKILLS.some(b=>b.id===id))throw Error('INVALID_SKILL');
    if(value&&typeof value==='object'&&(value.id!==id||!readableSkill(value)))throw Error('MISMATCH');
    this.busy=true;
    try{
      const items=this.current.slice();
      const at=items.findIndex(i=>i.id===id);
      if(typeof value==='boolean'){
        if(at<0)throw Error('NO_SKILL');
        if(this.unreadable.has(id)){
          if(value)throw Error('INVALID_SKILL');
          return;
        }
        items[at]={...items[at],active:value};
      }else{
        if(at>=0)items.splice(at,1);
        if(value)items.push({...clone(value),active:false});
      }
      const raw=JSON.stringify(items);
      await this.save(raw);this.update(items,[id]);
    }finally{this.busy=false;}
  }
}
