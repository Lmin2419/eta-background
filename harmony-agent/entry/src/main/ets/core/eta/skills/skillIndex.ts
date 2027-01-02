// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/skill/SkillRuntime.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {BuiltinSkill,SKILL_JOURNAL,SKILL_ROOT,SKILL_WORK,SkillEntry,SkillRegistry,SkillRegistryEntry,SkillRecoveryRequired,validSkillId,SKILL_LIMITS} from './skillTypes';
import {SkillFileSystem,prepareSkillRoots,makeSkillOperation,removeSkillTree,skillFiles} from './skillFiles';
import {SkillRecoveryRecord,completeSkillRecovery,recoverSkillOperations,writeSkillJournal} from './skillRecovery';
import {normalizeSkillLookup,parseIndentedBlock,parseSkillText,sanitizeSkillId} from './skillParser';
export class SkillIndexService {
 private tail:Promise<void>=Promise.resolve();private cached:SkillEntry[]|null=null;private seeded=false;
 constructor(readonly fs:SkillFileSystem,readonly registry:SkillRegistry,readonly builtins:BuiltinSkill[]){}
 async locked<T>(action:()=>Promise<T>):Promise<T>{const run=this.tail.then(async()=>{await prepareSkillRoots(this.fs);const release=await this.fs.lock();try{const recovered=await recoverSkillOperations(this.fs);await completeSkillRecovery(this.fs,this.registry,recovered);if(recovered.length)this.invalidate();return await action();}finally{await release();}});this.tail=run.then(()=>{},()=>{});return run;}
 invalidate():void{this.cached=null;}
 isBuiltinSkillId(id:string):boolean{return this.builtins.some(b=>b.id===id);}
 private async copyBuiltin(b:BuiltinSkill):Promise<void>{const path=SKILL_ROOT+'/'+b.id;await removeSkillTree(this.fs,path);await this.fs.mkdir(path);for(const f of b.files){const target=path+'/'+f.path;await this.fs.mkdir(target.slice(0,target.lastIndexOf('/')));await this.fs.write(target,this.fs.encode(f.content));}}
 // SkillRuntime.kt @ bc970716 retires only ids previously registered as
 // bundled. Keep the files out of the index, under the private work root,
 // in case an older version wrote user notes alongside the bundled skill.
 private async retire(state:Record<string,SkillRegistryEntry>,id:string):Promise<void>{
  if(!validSkillId(id)||state[id]?.source!=='builtin'||this.isBuiltinSkillId(id))return;
  const directory=SKILL_ROOT+'/'+id;
  const installed=state[id].installState==='installed'&&await this.fs.kind(directory)!==null;
  const archive=SKILL_WORK+'/retired-'+id+'-'+this.fs.uuid();
  if(installed){
   if(await this.fs.kind(archive)!==null)throw new SkillRecoveryRequired();
   await this.fs.move(directory,archive);
  }
  delete state[id];
  try{await this.registry.write(state);}
  catch(error){
   if(installed)await this.fs.move(archive,directory);
   throw error;
  }
 }
 private async seedUnlocked():Promise<void>{
  if(this.seeded)return;
  const state=await this.registry.read();
  for(const id of Object.keys(state))await this.retire(state,id);
  let changed=false;
  for(const b of this.builtins){
   const existing=state[b.id];
   if(existing?.installState==='removed_builtin'||existing?.source==='user')continue;
   const root=SKILL_ROOT+'/'+b.id,manifest=root+'/SKILL.md';
   if(await this.fs.kind(root)!=='directory'||await this.fs.kind(manifest)!=='file')await this.copyBuiltin(b);
   else if(existing?.source==='builtin'){
    // Updating just the manifest must leave data/ and other files intact.
    const latest=b.files.find(file=>file.path==='SKILL.md')?.content;
    if(latest!==undefined){
     let current:string;
     try{current=this.fs.decode(await this.fs.read(manifest,SKILL_LIMITS.maxSkillFileBytes));}
     catch{continue;} // The scan exposes this entry for explicit removal/reinstallation.
     if(current!==latest)await this.fs.atomicWrite(manifest,this.fs.encode(latest));
    }
   }
   if(existing?.source==='builtin'&&existing.installState==='installed')continue;
   state[b.id]={enabled:true,source:'builtin',installState:'installed'};changed=true;
  }
  if(changed)await this.registry.write(state);
  this.seeded=true;this.invalidate();
 }
 seedBuiltinSkillsIfNeeded():Promise<void>{return this.locked(()=>this.seedUnlocked());}
 private unavailableEntry(root:string,state:Record<string,SkillRegistryEntry>):SkillEntry{
  const id=sanitizeSkillId(root.slice(root.lastIndexOf('/')+1));
  const builtin=this.builtins.find(b=>b.id===id);
  return {id,name:builtin?.name||id,description:'',rootPath:root,skillFilePath:root+'/SKILL.md',
   compatibility:null,metadata:{},hasScripts:false,hasReferences:false,hasAssets:false,hasEvals:false,
   enabled:false,source:state[id]?.source||(builtin?'builtin':'user'),installed:true,readable:false};
 }
 private async installedEntry(path:string,state:Record<string,SkillRegistryEntry>):Promise<SkillEntry>{
  const root=path.slice(0,-9);
  try{
   const raw=this.fs.decode(await this.fs.read(path,SKILL_LIMITS.maxSkillFileBytes));
   const fm=parseSkillText(raw).frontmatter;
   if(!Object.keys(fm).length)return this.unavailableEntry(root,state);
   const id=sanitizeSkillId(root.slice(root.lastIndexOf('/')+1),fm.name),s=state[id];
   return {id,name:fm.name?.trim()?fm.name:id,description:(fm.description||'').trim(),rootPath:root,
    skillFilePath:path,compatibility:fm.compatibility?.trim()||null,metadata:parseIndentedBlock(fm.metadata||''),
    hasScripts:await this.fs.kind(root+'/scripts')==='directory',hasReferences:await this.fs.kind(root+'/references')==='directory',
    hasAssets:await this.fs.kind(root+'/assets')==='directory',hasEvals:await this.fs.kind(root+'/evals')==='directory',
    enabled:s?.enabled??true,source:s?.source||(this.isBuiltinSkillId(id)?'builtin':'user'),installed:true,readable:true};
  }catch{return this.unavailableEntry(root,state);}
 }
 async listUnlocked(forceRefresh=false):Promise<SkillEntry[]>{if(forceRefresh){this.seeded=false;this.invalidate();}await this.seedUnlocked();if(this.cached)return this.cached.map(e=>({...e,metadata:{...e.metadata}}));const state=await this.registry.read(),entries:SkillEntry[]=[];
  // A failed registry or root read still blocks writes. Isolate only known
  // child directories, without following directory or manifest symlinks.
  for(const name of await this.fs.list(SKILL_ROOT)){
   if(name==='.git')continue;
   const root=SKILL_ROOT+'/'+name;
   if(await this.fs.kind(root)!=='directory')continue;
   try{
    const files=await skillFiles(this.fs,root);
    for(const path of files)entries.push(await this.installedEntry(path,state));
   }catch{entries.push(this.unavailableEntry(root,state));}
  }
  for(const b of this.builtins)if(!entries.some(e=>e.id===b.id)&&state[b.id]?.installState==='removed_builtin')entries.push({id:b.id,name:b.name||b.id,description:b.description,rootPath:SKILL_ROOT+'/'+b.id,skillFilePath:SKILL_ROOT+'/'+b.id+'/SKILL.md',compatibility:null,metadata:{},hasScripts:false,hasReferences:false,hasAssets:false,hasEvals:false,enabled:state[b.id]?.enabled??false,source:'builtin',installed:false});
  const compare=(a:string,b:string)=>a<b?-1:a>b?1:0;entries.sort((a,b)=>Number(b.installed)-Number(a.installed)||((a.source==='builtin'?0:2)-(b.source==='builtin'?0:2))||compare(a.name.toLowerCase(),b.name.toLowerCase()));this.cached=entries;return entries.map(e=>({...e,metadata:{...e.metadata}}));
 }
 listSkillsForManagement(forceRefresh=false):Promise<SkillEntry[]>{return this.locked(()=>this.listUnlocked(forceRefresh));}
 async findInstalledSkill(value:string):Promise<SkillEntry|null>{const lookup=normalizeSkillLookup(value);if(!lookup)return null;const entries=(await this.listSkillsForManagement()).filter(e=>e.installed&&e.enabled&&e.readable!==false);for(const key of ['id','name','skillFilePath','rootPath'] as const){const found=entries.find(e=>normalizeSkillLookup(e[key])===lookup);if(found)return found;}return null;}
 setSkillEnabled(id:string,enabled:boolean):Promise<void>{return this.locked(async()=>{const entry=(await this.listUnlocked()).find(e=>e.id===id&&e.installed);if(!entry)throw new Error('SKILL_NOT_FOUND');if(enabled&&entry.readable===false)throw new Error('INVALID_SKILL');const state=await this.registry.read();state[id]={enabled,source:entry.source,installState:'installed'};await this.registry.write(state);this.invalidate();});}
 async snapshotRecords(ids:string[]):Promise<SkillRecoveryRecord[]>{const state=await this.registry.read(),records:SkillRecoveryRecord[]=[];for(const id of ids)records.push({id,originalTargetExisted:await this.fs.kind(SKILL_ROOT+'/'+id)!==null,backupCompleted:false,newTargetCommitted:false,registry:state[id]?{...state[id]}:null});return records;}
 async registerUsers(ids:string[]):Promise<void>{const state=await this.registry.read();for(const id of ids){if(this.isBuiltinSkillId(id))throw new Error('BUILTIN_CONFLICT');state[id]={enabled:true,source:'user',installState:'installed'};}await this.registry.write(state);this.invalidate();}
 deleteSkill(id:string):Promise<boolean>{return this.locked(async()=>{if(!validSkillId(id))return false;const entry=(await this.listUnlocked()).find(e=>e.id===id&&e.installed);if(!entry||entry.rootPath!==SKILL_ROOT+'/'+id||await this.fs.kind(entry.rootPath)!=='directory')return false;const operation=await makeSkillOperation(this.fs),records=await this.snapshotRecords([id]);await this.fs.mkdir(operation+'/backup');let registryStarted=false;
  try{await writeSkillJournal(this.fs,operation,records);await this.fs.move(entry.rootPath,operation+'/backup/'+id);records[0].backupCompleted=true;await writeSkillJournal(this.fs,operation,records);registryStarted=true;const state=await this.registry.read();if(entry.source==='builtin')state[id]={enabled:false,source:'builtin',installState:'removed_builtin'};else delete state[id];await this.registry.write(state);this.invalidate();await this.fs.unlink(operation+'/'+SKILL_JOURNAL);return true;
  }catch(error){if(await this.fs.kind(operation+'/'+SKILL_JOURNAL)!==null)await completeSkillRecovery(this.fs,this.registry,await recoverSkillOperations(this.fs));this.invalidate();if(registryStarted)throw error;return false;}finally{if(await this.fs.kind(operation+'/'+SKILL_JOURNAL)===null)try{await removeSkillTree(this.fs,operation);}catch(_){/* safe orphan */}}
 });}
 installBuiltinSkill(id:string):Promise<void>{return this.locked(async()=>{const builtin=this.builtins.find(b=>b.id===id);if(!builtin)throw new Error('BUILTIN_NOT_FOUND');await this.copyBuiltin(builtin);const state=await this.registry.read();state[id]={enabled:true,source:'builtin',installState:'installed'};await this.registry.write(state);this.invalidate();});}
}
