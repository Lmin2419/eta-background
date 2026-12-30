// CharacterRepository.kt / CharacterBackupData.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Size } from '../eta/searchSuggestionsBudget';
import { isChatImage } from '../pang/media/attachmentKeys';
// Local role cards and persona/plot notes share one atomic document.
import { StoryNotebook, StoryPersona, CharacterStory, defaultPersona, notebook, parseStory, persona } from '../pang/library/story';
export interface LocalRole { id: string; name: string; description: string; favorite?:boolean; avatarKey?:string; cardJson?:string }
export interface LocalRoleDraft { name: string; description: string; avatarKey?:string; cardJson?:string }
export interface LocalRoleWriteResult { record:LocalRole; records:LocalRole[]; display:LocalRole[] }
export interface LocalRoleStorage { read():Promise<string>; write(value:string):Promise<void> }
interface RoleDocument { version:1; roles:LocalRole[]; notebook?:StoryNotebook; recent?:string[] }
const MAX_NAME=512;
const validId=(id:string):boolean=>/^[A-Za-z0-9_-]{1,128}$/.test(id);
function plainRecord(raw:unknown):raw is Record<string,unknown>{return raw!==null&&typeof raw==='object'&&!Array.isArray(raw);}
function exact(raw:Record<string,unknown>,keys:string[]):boolean{return Object.keys(raw).length===keys.length&&keys.every(key=>Object.prototype.hasOwnProperty.call(raw,key));}
export function roleNameProblem(name:string):string{
  if(typeof name!=='string'||!name.trim())return 'required';
  if(name.length>MAX_NAME)return 'length';
  return /[\u0000-\u001f\u007f]/.test(name)?'invalid':'';
}
export function validLocalRoleDraft(draft:LocalRoleDraft):boolean {
  return !roleNameProblem(draft.name)&&typeof draft.description==='string'&&
    (draft.avatarKey===undefined||draft.avatarKey===''||isChatImage(draft.avatarKey))&&
    !/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(draft.description);
}
/** Existing v1 records remain valid and byte-shaped as before when unfavorited.
 * Never introduce another document or a schema version for this local flag. */
export function copyLocalRole(role:LocalRole):LocalRole{
  const copy:LocalRole={id:role.id,name:role.name,description:role.description};
  if(role.favorite===true)copy.favorite=true;
  if(role.avatarKey)copy.avatarKey=role.avatarKey;
  if(role.cardJson)copy.cardJson=role.cardJson;
  return copy;
}
export function roleCard(role:LocalRole):string{
  const card:unknown=JSON.parse(role.cardJson||'{}');
  if(!plainRecord(card))throw Error('role storage invalid');
  const fields=plainRecord(card.data)?card.data:card;
  fields.name=role.name;fields.description=role.description;
  return JSON.stringify(card);
}
function parse(raw:string):RoleDocument{
  if(raw==='')return {version:1,roles:[]};
  let doc:unknown;
  try{doc=JSON.parse(raw);}catch(_){throw Error('role storage invalid');}
  if(!plainRecord(doc)||doc.version!==1||!Array.isArray(doc.roles))throw Error('role storage invalid');
  const keys=['version','roles'];
  if(doc.notebook!==undefined)keys.push('notebook');
  if(doc.recent!==undefined)keys.push('recent');
  if(!exact(doc,keys))throw Error('role storage invalid');
  const result:LocalRole[]=[]; const ids=new Set<string>();
  for(const row of doc.roles){
    if(!plainRecord(row))throw Error('role storage invalid');
    const hasFavorite=Object.prototype.hasOwnProperty.call(row,'favorite');
    const fields=['id','name','description'];
    if(hasFavorite)fields.push('favorite');
    if(row.avatarKey!==undefined){
      if(typeof row.avatarKey!=='string'||!isChatImage(row.avatarKey))throw Error('role storage invalid');
      fields.push('avatarKey');
    }
    if(row.cardJson!==undefined){
      if(typeof row.cardJson!=='string'||!plainRecord(JSON.parse(row.cardJson)))throw Error('role storage invalid');
      fields.push('cardJson');
    }
    if(!exact(row,fields)||
      (hasFavorite&&typeof row.favorite!=='boolean')||typeof row.id!=='string'||typeof row.name!=='string'||typeof row.description!=='string'||
      !validId(row.id)||ids.has(row.id)||!validLocalRoleDraft({name:row.name,description:row.description}))throw Error('role storage invalid');
    result.push(copyLocalRole({id:row.id,name:row.name,description:row.description,avatarKey:row.avatarKey as string|undefined,cardJson:row.cardJson as string|undefined,favorite:row.favorite===true}));ids.add(row.id);
  }
  const parsed:RoleDocument={version:1,roles:result};
  if(doc.notebook!==undefined)parsed.notebook=notebook(doc.notebook);
  if(doc.recent!==undefined){
    if(!Array.isArray(doc.recent)||doc.recent.length>ids.size)throw Error('role storage invalid');
    const recent:string[]=[];
    for(const id of doc.recent){
      if(typeof id!=='string'||!ids.delete(id))throw Error('role storage invalid');
      recent.push(id);
    }
    parsed.recent=recent;
  }
  return parsed;
}
// CharacterLibraryStore.filteredCharacters orders each favorite section by most recent
// successful update. Keep v1 records and backup iteration in their original order.
// Older cards with no known update history keep their relative position.
function displayOrder(doc:RoleDocument):LocalRole[]{
  if(!doc.recent?.length)return doc.roles.slice();
  const remaining=new Map(doc.roles.map(row=>[row.id,row]));
  const result:LocalRole[]=[];
  for(const id of doc.recent){
    const row=remaining.get(id);
    if(row){result.push(row);remaining.delete(id);}
  }
  return result.concat(Array.from(remaining.values()));

}
function same(a:LocalRole,b:LocalRole):boolean{return a.id===b.id&&a.avatarKey===b.avatarKey&&a.cardJson===b.cardJson&&a.name===b.name&&a.description===b.description&&(a.favorite===true)===(b.favorite===true);}
/** A single host-owned instance serializes all operations. The underlying document
 * storage atomically replaces this one explicitly scoped value. It never scans
 * other documents; an invalid old value fails closed, never silently overwritten. */
export class PangLocalRoleRepository {
  private tail:Promise<void>=Promise.resolve();
  constructor(private storage:LocalRoleStorage,private id:()=>string,private initial?:()=>LocalRoleDraft){}
  /** An absent document means first use. An empty document records an intentional
   * deletion, so neither reopening nor restoring an empty library reseeds it. */
  ensureDefaultCharacter():Promise<void>{
    return this.serial(async()=>{
      if(!this.initial||await this.storage.read()!=='')return;
      const draft=this.initial();
      if(!validLocalRoleDraft(draft))throw Error('role draft invalid');
      const record:LocalRole={id:this.reserveId(),...draft};
      await this.write({version:1,roles:[record]});
    });
  }
  private serial<T>(action:()=>Promise<T>):Promise<T>{const result=this.tail.then(action);this.tail=result.then(()=>{},()=>{});return result;}
  async list(recentFirst=false):Promise<LocalRole[]>{
    return this.serial(async()=>{
      const doc=parse(await this.storage.read());
      return recentFirst?displayOrder(doc):doc.roles;
    });
  }
  notes():Promise<StoryNotebook>{return this.serial(async()=>notebook(parse(await this.storage.read()).notebook));}
  private write(doc:RoleDocument):Promise<void>{
    const raw=JSON.stringify(doc);
    return this.storage.write(raw);
  }
  private async commitRole(doc:RoleDocument,next:LocalRole):Promise<LocalRoleWriteResult>{
    if(doc.roles.length>1)doc.recent=[next.id,...(doc.recent||[]).filter(id=>id!==next.id)];
    await this.write(doc);
    return {record:copyLocalRole(next),records:doc.roles.map(copyLocalRole),display:displayOrder(doc).map(copyLocalRole)};
  }
  savePersona(value:StoryPersona):Promise<void>{
    return this.serial(async()=>{
      const doc=parse(await this.storage.read()),notes=notebook(doc.notebook);
      notes.persona=persona(value);doc.notebook=notes;await this.write(doc);
    });
  }
  saveMemory(id:string,value:string,expected:string,visible:()=>boolean=()=>true):Promise<boolean>{
    return this.serial(async()=>{
      const doc=parse(await this.storage.read()),notes=notebook(doc.notebook);
      if(!doc.roles.some(role=>role.id===id))throw Error('role missing');
      if((notes.memories.find(m=>m.characterId===id)?.memoryMd||'')!==expected)return false;
      notes.memories=notes.memories.filter(m=>m.characterId!==id);
      if(value)notes.memories.push({characterId:id,memoryMd:value});
      doc.notebook=notebook(notes);if(!visible())return false;await this.write(doc);return true;
    });
  }
  story(role:LocalRole,usePersona:boolean,defaultUserName=''):Promise<CharacterStory>{
    const expected=copyLocalRole(role);
    return this.serial(async()=>{
      const doc=parse(await this.storage.read()),current=doc.roles.find(r=>r.id===expected.id);
      if(!current||!same(current,expected))throw Error('role changed');
      const user=usePersona?notebook(doc.notebook).persona:defaultPersona(defaultUserName);
      return parseStory({characterId:current.id,avatarKey:current.avatarKey,characterName:current.name,userName:user.name,userDescription:user.description,
        cardSnapshotJson:roleCard(current)});
    });
  }
  /** Allocate once, before staging a portrait. save and duplicate still check the committed document. */
  reserveId():string{
    const id=this.id();
    if(!validId(id))throw Error('role id invalid');
    return id;
  }
  save(draft:LocalRoleDraft,expected:LocalRole|null,reservedId='',favorite=false):Promise<LocalRoleWriteResult>{
    const copy={name:draft.name,description:draft.description,avatarKey:draft.avatarKey,cardJson:draft.cardJson};
    const old=expected?{...expected}:null;
    return this.serial(async()=>{
      if(!validLocalRoleDraft(copy))throw Error('role draft invalid');
      if(copy.cardJson!==undefined&&!plainRecord(JSON.parse(copy.cardJson)))throw Error('role card invalid');
      const doc=parse(await this.storage.read());
      let next:LocalRole;
      if(old){
        const index=doc.roles.findIndex(role=>role.id===old.id);
        if(index<0||!same(doc.roles[index],old))throw Error('role changed');
        next=copyLocalRole({...doc.roles[index],cardJson:copy.cardJson??doc.roles[index].cardJson,avatarKey:copy.avatarKey??doc.roles[index].avatarKey,name:copy.name.trim(),description:copy.description,favorite:doc.roles[index].favorite});
        doc.roles[index]=next;
      }else{
        const id=reservedId||this.reserveId();
        if(!validId(id)||doc.roles.some(role=>role.id===id))throw Error('role id invalid');
        next=copyLocalRole({id,favorite,name:copy.name.trim(),description:copy.description,avatarKey:copy.avatarKey,cardJson:copy.cardJson});doc.roles.push(next);
      }
      if(copy.cardJson!==undefined){
        next.cardJson=roleCard(next);
        if(utf8Size(next.cardJson)>16*1024*1024)throw Error('CARD_TOO_LARGE');
      }
      return this.commitRole(doc,next);
    });
  }
  /** Android CharacterRepository.duplicate @ bc970716: copy the current local
   * record under the caller's localized copy name, with a separate identity.
   * Never overwrite the source or merge with a changed record. */
  duplicate(expected:LocalRole,copyName:string,reservedId='',portrait=''):Promise<LocalRoleWriteResult>{
    const old={...expected};
    return this.serial(async()=>{
      const doc=parse(await this.storage.read());
      const index=doc.roles.findIndex(role=>role.id===old.id);
      if(index<0||!same(doc.roles[index],old))throw Error('role changed');
      const copy={name:copyName,description:doc.roles[index].description};
      if(!validLocalRoleDraft(copy)||copy.name.trim()===old.name)throw Error('role draft invalid');
      const id=reservedId||this.reserveId();
      if(portrait&&!isChatImage(portrait))throw Error('role portrait invalid');
      if(!validId(id)||doc.roles.some(role=>role.id===id))throw Error('role id invalid');
      const next=copyLocalRole({id,avatarKey:portrait,cardJson:old.cardJson,name:copy.name.trim(),description:copy.description,favorite:doc.roles[index].favorite});
      doc.roles.push(next);
      return this.commitRole(doc,next);
    });
  }
  /** Android CharacterLibraryStore.toggleFavorite @ bc970716. Only the
   * exact currently visible local record may change; stale or failed writes
   * must not publish a speculative favorite state. */
  toggleFavorite(expected:LocalRole):Promise<LocalRoleWriteResult>{
    const old=copyLocalRole(expected);
    return this.serial(async()=>{
      const doc=parse(await this.storage.read()),index=doc.roles.findIndex(role=>role.id===old.id);
      if(index<0||!same(doc.roles[index],old))throw Error('role changed');
      const next=copyLocalRole({...old,favorite:old.favorite!==true});
      doc.roles[index]=next;
      return this.commitRole(doc,next);
    });
  }
  remove(expected:LocalRole,confirmed:boolean,recentFirst=false):Promise<LocalRole[]>{
    const old={...expected};
    return this.serial(async()=>{
      if(confirmed!==true)throw Error('role delete not confirmed');
      const doc=parse(await this.storage.read()),index=doc.roles.findIndex(role=>role.id===old.id);
      if(index<0||!same(doc.roles[index],old))throw Error('role changed');
      doc.roles.splice(index,1);
      if(doc.recent)doc.recent=doc.roles.length>1?doc.recent.filter(id=>id!==old.id):undefined;
      if(doc.notebook)doc.notebook.memories=doc.notebook.memories.filter(m=>m.characterId!==old.id);
      await this.write(doc);
      return recentFirst?displayOrder(doc):doc.roles.map(copyLocalRole);
    });
  }
}
