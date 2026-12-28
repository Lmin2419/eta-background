// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/skill/SkillPackageInstaller.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {SkillCandidate,SkillConflict,SkillInstallResult,SkillPackageLimits,SKILL_LIMITS,SKILL_ROOT,SKILL_JOURNAL,SkillRecoveryRequired,checkSkillCancelled,skillFail,skillFailure} from './skillTypes';
import {SkillFileSystem,SkillMover,makeSkillOperation,removeSkillTree,safeSkillTree,skillFiles} from './skillFiles';
import {SkillIndexService} from './skillIndex';
import {SkillZipCodec,extractSkillZip,validateSkillRelativePath} from './skillZip';
import {validateSkillText} from './skillParser';
import {completeSkillRecovery,recoverSkillOperations,writeSkillJournal} from './skillRecovery';
export type SkillArchiveReader=(maxBytes:number)=>Promise<Uint8Array>;
export interface LocalSkillInstallOptions {replaceUserSkill?:boolean;expectedReplacementId?:string|null;expectedArchiveSha256?:string|null;isCancelled?:()=>boolean;}
export interface RepositorySkillInstallOptions {replaceUserSkills?:boolean;expectedReplacementIds?:string[];isCancelled?:()=>boolean;}
export class SkillPackageInstaller {
 private fs:SkillFileSystem;private move:SkillMover;
 constructor(private index:SkillIndexService,private codec:SkillZipCodec,private limits:SkillPackageLimits=SKILL_LIMITS,move?:SkillMover,private builtinIdLookup:(id:string)=>boolean=id=>index.isBuiltinSkillId(id)){this.fs=index.fs;this.move=move||((a,b)=>this.fs.move(a,b));}
 private async archive<T>(open:SkillArchiveReader,cancel:()=>boolean,action:(operation:string,root:string,sha:string)=>Promise<T>):Promise<T|SkillInstallResult>{let operation='';try{operation=await makeSkillOperation(this.fs);checkSkillCancelled(cancel);const bytes=await open(this.limits.maxArchiveBytes);if(bytes.length>this.limits.maxArchiveBytes)skillFail('ARCHIVE_TOO_LARGE');checkSkillCancelled(cancel);const sha=await this.codec.sha256(bytes);await extractSkillZip(bytes,operation+'/extracted',this.fs,this.codec,this.limits,cancel);return await action(operation,operation+'/extracted',sha);}catch(error){return skillFailure(error);}finally{if(operation&&await this.fs.kind(operation+'/'+SKILL_JOURNAL)===null)try{await removeSkillTree(this.fs,operation);}catch(_){/* no journal, no committed data in this directory */}}}
 private async discover(root:string,cancel:()=>boolean):Promise<SkillCandidate[]>{const result:SkillCandidate[]=[];for(const file of await skillFiles(this.fs,root)){checkSkillCancelled(cancel);let raw:string;try{raw=this.fs.decode(await this.fs.read(file,this.limits.maxSkillFileBytes));}catch(_){skillFail('INVALID_SKILL');}const meta=validateSkillText(raw),directory=file.slice(0,-9);result.push({id:meta.name,name:meta.name,description:meta.description,relativePath:directory===root?'.':directory.slice(root.length+1),directory});}return result.sort((a,b)=>a.relativePath<b.relativePath?-1:a.relativePath>b.relativePath?1:0);}
 private async repositoryRoot(extracted:string):Promise<string>{const children=await this.fs.list(extracted);return children.length===1&&await this.fs.kind(extracted+'/'+children[0])==='directory'?extracted+'/'+children[0]:extracted;}
 private async singleCandidate(root:string,cancel:()=>boolean):Promise<SkillCandidate>{
  const candidates=await this.discover(root,cancel);
  if(!candidates.length)skillFail('NO_SKILL_FOUND');
  if(candidates.length>1)skillFail('MULTIPLE_SKILLS_FOUND');
  return candidates[0];
 }
 async inspectLocalZip(open:SkillArchiveReader,cancel:()=>boolean=()=>false):Promise<{kind:'inspection';candidates:SkillCandidate[];archiveSha256:string}|SkillInstallResult>{
  return this.archive(open,cancel,async(_operation,root,archiveSha256)=>{
   const candidate=await this.singleCandidate(root,cancel);
   return {kind:'inspection' as const,candidates:[{...candidate,directory:candidate.relativePath}],archiveSha256};
  });
 }
 async installLocalZip(open:SkillArchiveReader,options:LocalSkillInstallOptions={}):Promise<SkillInstallResult>{
  const cancel=options.isCancelled||(()=>false);
  return await this.archive(open,cancel,async(operation,root,sha)=>{
   const candidate=await this.singleCandidate(root,cancel),digest=options.expectedArchiveSha256?.trim();
   if(options.expectedArchiveSha256!=null&&(!digest||!/^[a-f0-9]{64}$/.test(digest)||sha!==digest))skillFail('INVALID_SELECTION');
   if(options.replaceUserSkill){
    if(!digest||candidate.id!==options.expectedReplacementId?.trim())skillFail('INVALID_SELECTION');
   }else if(options.expectedReplacementId!=null)skillFail('INVALID_SELECTION');
   return this.commit(operation,[candidate],!!options.replaceUserSkill,cancel,sha);
  }) as SkillInstallResult;
 }
 async inspectRepositoryZip(open:SkillArchiveReader,isCancelled:()=>boolean=()=>false):Promise<{kind:'inspection';candidates:SkillCandidate[]}|SkillInstallResult>{return this.archive(open,isCancelled,async(_operation,root)=>{const candidates=await this.discover(await this.repositoryRoot(root),isCancelled);if(!candidates.length)skillFail('NO_SKILL_FOUND');return {kind:'inspection' as const,candidates};});}
 async installRepositoryZip(open:SkillArchiveReader,paths:string[],options:RepositorySkillInstallOptions={}):Promise<SkillInstallResult>{const selection=[...paths],expected=[...new Set(options.expectedReplacementIds||[])],cancel=options.isCancelled||(()=>false);return await this.archive(open,cancel,async(operation,root)=>{if(!selection.length)skillFail('INVALID_SELECTION');const all=await this.discover(await this.repositoryRoot(root),cancel);if(!all.length)skillFail('NO_SKILL_FOUND');const normalized=selection.map(p=>{const value=p.trim().replace(/\/$/,'');return value==='.'?value:validateSkillRelativePath(value,'INVALID_SELECTION').join('/');});if(new Set(normalized).size!==normalized.length)skillFail('INVALID_SELECTION');const selected=normalized.map(path=>{const found=all.find(c=>c.relativePath===path);if(!found)skillFail('INVALID_SELECTION');return found;});if(selected.some(c=>all.some(n=>n.directory.startsWith(c.directory+'/'))))skillFail('INVALID_SELECTION');const ids=[...new Set(selected.map(c=>c.id))].sort();if(options.replaceUserSkills?(!expected.length||JSON.stringify(ids)!==JSON.stringify(expected.sort())):expected.length>0)skillFail('INVALID_SELECTION');return this.commit(operation,selected,!!options.replaceUserSkills,cancel,null);}) as SkillInstallResult;}
 private commit(operation:string,candidates:SkillCandidate[],replace:boolean,cancel:()=>boolean,sha:string|null):Promise<SkillInstallResult>{return this.index.locked(async()=>{
  checkSkillCancelled(cancel);if(new Set(candidates.map(c=>c.id)).size!==candidates.length)skillFail('DUPLICATE_SKILL_ID');const installed=await this.index.listUnlocked(true),conflicts:SkillConflict[]=[];
  for(const c of candidates){const target=SKILL_ROOT+'/'+c.id,existing=installed.find(e=>e.id===c.id);if(this.builtinIdLookup(c.id)){conflicts.push({id:c.id,name:c.name,existingSource:'builtin',replaceAllowed:false});continue;}const allowed=!!existing&&existing.source==='user'&&existing.installed&&existing.rootPath===target&&await safeSkillTree(this.fs,target);if(existing&&(!replace||!allowed))conflicts.push({id:c.id,name:c.name,existingSource:existing.source,replaceAllowed:allowed});else if(!existing&&await this.fs.kind(target)!==null)conflicts.push({id:c.id,name:c.name,existingSource:'unknown',replaceAllowed:false});}
  if(conflicts.length)return {kind:'conflict',conflicts:conflicts.sort((a,b)=>a.id<b.id?-1:a.id>b.id?1:0),archiveSha256:sha};checkSkillCancelled(cancel);
  await this.fs.mkdir(operation+'/backup');const records=await this.index.snapshotRecords(candidates.map(c=>c.id));
  try{await writeSkillJournal(this.fs,operation,records);for(const r of records){if(r.originalTargetExisted){await this.move(SKILL_ROOT+'/'+r.id,operation+'/backup/'+r.id);r.backupCompleted=true;await writeSkillJournal(this.fs,operation,records);}}for(const c of candidates){await this.move(c.directory,SKILL_ROOT+'/'+c.id);records.find(r=>r.id===c.id)!.newTargetCommitted=true;await writeSkillJournal(this.fs,operation,records);}await this.index.registerUsers(candidates.map(c=>c.id));await this.fs.unlink(operation+'/'+SKILL_JOURNAL);
  }catch(_){let recoveryRequired=false;try{if(await this.fs.kind(operation+'/'+SKILL_JOURNAL)!==null)await completeSkillRecovery(this.fs,this.index.registry,await recoverSkillOperations(this.fs,this.move));}catch(_){recoveryRequired=true;}this.index.invalidate();return {kind:'failure',code:'COMMIT_FAILED',recoveryRequired};}
  return {kind:'success',installed:candidates.map(c=>({id:c.id,name:c.name,description:c.description}))};
 });}
}
