// Manual app-local role notes only. No model, roleplay binding, file import, or network.
export interface LocalRole { id: string; name: string; description: string; favorite?:boolean }
export interface LocalRoleDraft { name: string; description: string }
export interface LocalRoleWriteResult { record:LocalRole; records:LocalRole[] }
export interface LocalRoleStorage { read():Promise<string>; write(value:string):Promise<void> }
interface RoleDocument { version:1; roles:LocalRole[] }
const MAX_ROLES=128;
const MAX_RAW=1_500_000;
const MAX_NAME=80;
const MAX_DESCRIPTION=2000;
const validId=(id:string):boolean=>/^[A-Za-z0-9_-]{1,100}$/.test(id);
function plainRecord(raw:unknown):raw is Record<string,unknown>{return raw!==null&&typeof raw==='object'&&!Array.isArray(raw);}
function exact(raw:Record<string,unknown>,keys:string[]):boolean{return Object.keys(raw).length===keys.length&&keys.every(key=>Object.prototype.hasOwnProperty.call(raw,key));}
export function validLocalRoleDraft(draft:LocalRoleDraft):boolean {
  return typeof draft.name==='string'&&typeof draft.description==='string'&&draft.name.trim().length>0&&
    draft.name.length<=MAX_NAME&&draft.description.length<=MAX_DESCRIPTION&&
    !/[\u0000-\u001f\u007f]/.test(draft.name)&&!/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(draft.description);
}
/** Existing v1 records remain valid and byte-shaped as before when unfavorited.
 * Never introduce another document or a schema version for this local flag. */
export function copyLocalRole(role:LocalRole):LocalRole{
  const copy:LocalRole={id:role.id,name:role.name,description:role.description};
  if(role.favorite===true)copy.favorite=true;
  return copy;
}
function parse(raw:string):RoleDocument{
  if(raw==='')return {version:1,roles:[]};
  if(raw.length>MAX_RAW)throw Error('role storage too large');
  let doc:unknown;
  try{doc=JSON.parse(raw);}catch(_){throw Error('role storage invalid');}
  if(!plainRecord(doc)||!exact(doc,['version','roles'])||doc.version!==1||!Array.isArray(doc.roles)||doc.roles.length>MAX_ROLES)throw Error('role storage invalid');
  const result:LocalRole[]=[]; const ids=new Set<string>();
  for(const row of doc.roles){
    if(!plainRecord(row))throw Error('role storage invalid');
    const hasFavorite=Object.prototype.hasOwnProperty.call(row,'favorite');
    if(!exact(row,hasFavorite?['id','name','description','favorite']:['id','name','description'])||
      (hasFavorite&&typeof row.favorite!=='boolean')||typeof row.id!=='string'||typeof row.name!=='string'||typeof row.description!=='string'||
      !validId(row.id)||ids.has(row.id)||!validLocalRoleDraft({name:row.name,description:row.description}))throw Error('role storage invalid');
    result.push(copyLocalRole({id:row.id,name:row.name,description:row.description,favorite:row.favorite===true}));ids.add(row.id);
  }
  return {version:1,roles:result};
}
function same(a:LocalRole,b:LocalRole):boolean{return a.id===b.id&&a.name===b.name&&a.description===b.description&&(a.favorite===true)===(b.favorite===true);}
/** A single host-owned instance serializes all operations. The underlying document
 * storage atomically replaces this one explicitly scoped value. It never scans
 * other documents; an invalid old value fails closed, never silently overwritten. */
export class PangLocalRoleRepository {
  private tail:Promise<void>=Promise.resolve();
  constructor(private storage:LocalRoleStorage,private id:()=>string){}
  private serial<T>(action:()=>Promise<T>):Promise<T>{const result=this.tail.then(action);this.tail=result.then(()=>{},()=>{});return result;}
  async list():Promise<LocalRole[]>{return this.serial(async()=>parse(await this.storage.read()).roles);}
  save(draft:LocalRoleDraft,expected:LocalRole|null):Promise<LocalRoleWriteResult>{
    const copy={name:draft.name,description:draft.description};
    const old=expected?{...expected}:null;
    return this.serial(async()=>{
      if(!validLocalRoleDraft(copy))throw Error('role draft invalid');
      const doc=parse(await this.storage.read());
      let next:LocalRole;
      if(old){
        const index=doc.roles.findIndex(role=>role.id===old.id);
        if(index<0||!same(doc.roles[index],old))throw Error('role changed');
        next=copyLocalRole({id:old.id,name:copy.name.trim(),description:copy.description,favorite:doc.roles[index].favorite});
        doc.roles[index]=next;
      }else{
        if(doc.roles.length>=MAX_ROLES)throw Error('role limit');
        const id=this.id();
        if(!validId(id)||doc.roles.some(role=>role.id===id))throw Error('role id invalid');
        next={id,name:copy.name.trim(),description:copy.description};doc.roles.push(next);
      }
      await this.storage.write(JSON.stringify(doc));
      return {record:{...next},records:doc.roles.map(role=>({...role}))};
    });
  }
  /** Android CharacterRepository.duplicate @ bc970716: copy the current local
   * record under the caller's localized copy name, with a separate identity.
   * Never overwrite the source or merge with a changed record. */
  duplicate(expected:LocalRole,copyName:string):Promise<LocalRoleWriteResult>{
    const old={...expected};
    return this.serial(async()=>{
      const doc=parse(await this.storage.read());
      const index=doc.roles.findIndex(role=>role.id===old.id);
      if(index<0||!same(doc.roles[index],old))throw Error('role changed');
      const copy={name:copyName,description:doc.roles[index].description};
      if(!validLocalRoleDraft(copy)||copy.name.trim()===old.name)throw Error('role draft invalid');
      if(doc.roles.length>=MAX_ROLES)throw Error('role limit');
      const id=this.id();
      if(!validId(id)||doc.roles.some(role=>role.id===id))throw Error('role id invalid');
      const next=copyLocalRole({id,name:copy.name.trim(),description:copy.description,favorite:doc.roles[index].favorite});
      doc.roles.push(next);
      await this.storage.write(JSON.stringify(doc));
      return {record:{...next},records:doc.roles.map(role=>({...role}))};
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
      const next=copyLocalRole({id:old.id,name:old.name,description:old.description,favorite:old.favorite!==true});
      doc.roles[index]=next;
      await this.storage.write(JSON.stringify(doc));
      return {record:copyLocalRole(next),records:doc.roles.map(copyLocalRole)};
    });
  }
  remove(expected:LocalRole,confirmed:boolean):Promise<LocalRole[]>{
    const old={...expected};
    return this.serial(async()=>{
      if(confirmed!==true)throw Error('role delete not confirmed');
      const doc=parse(await this.storage.read()),index=doc.roles.findIndex(role=>role.id===old.id);
      if(index<0||!same(doc.roles[index],old))throw Error('role changed');
      doc.roles.splice(index,1);
      await this.storage.write(JSON.stringify(doc));
      return doc.roles.map(role=>({...role}));
    });
  }
}
