// Native adapter for ProjectEditorSheet.kt and ProjectRunContext.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { fileIo as fs, fileShare, picker } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { DiagnosticLog } from '../core/diagnostics';
import { ProjectDirectory, ProjectGuide, projectGuide, projectGuideBytes, projectGuideCandidates, projectUri, projectRelativePath } from '../core/pang/library/projectDirectory';

function projectPermissionCode(error:BusinessError|undefined):string{
  // A picker may reject without a BusinessError or with an unreadable
  // code. Keep arbitrary payloads, names and paths out of diagnostics.
  try{
    const code=error?.code;
    if(typeof code==='number'&&Number.isSafeInteger(code))return String(code);
  }catch(_){}
  return '';
}
async function completed(operation:Promise<void>):Promise<void>{
  // A missing promise is not a completed system permission change.
  if(!operation||typeof operation.then!=='function')throw Error('project permission');
  await operation;
}

export class ProjectDirectories implements ProjectDirectory {
  private context:common.UIAbilityContext;
  private diagnostics:DiagnosticLog;
  private picked:string='';
  constructor(context:common.UIAbilityContext,diagnostics:DiagnosticLog){
    this.context=context;this.diagnostics=diagnostics;
  }
  private policy(uri:string):fileShare.PolicyInfo[]{
    if(!uri)throw Error('empty directory');
    return [{uri:projectUri(uri),operationMode:fileShare.OperationMode.READ_MODE}];
  }
  private async granted(policies:fileShare.PolicyInfo[]):Promise<boolean>{
    const flags=await fileShare.checkPersistentPermission(policies);
    if(!Array.isArray(flags)||flags.length!==1||typeof flags[0]!=='boolean')throw Error('project permission');
    return flags[0];
  }
  async choose(initial:string=''):Promise<string>{
    // DirectoryBrowserDialog.kt restarts at the folder belonging to this
    // project. A lost grant must not block reselecting a new directory.
    this.picked='';
    try{
      const options:picker.DocumentSelectOptions={maxSelectNumber:1,selectMode:picker.DocumentSelectMode.FOLDER};
      if(initial){
        try{
          if(await this.granted(this.policy(initial)))options.defaultFilePathUri=initial;
        }catch(e){this.diagnostics.record('storage','project.directory.initial',projectPermissionCode(e as BusinessError|undefined));}
      }
      const uris=await new picker.DocumentViewPicker(this.context).select(options);
      if(!uris?.length)return '';
      if(!Array.isArray(uris)||uris.length!==1||!uris[0])throw Error('project picker');
      this.picked=projectUri(uris[0].replace(/\/+$/,''));
      if(!this.picked)throw Error('project picker');
      return this.picked;
    }catch(e){
      this.diagnostics.record('storage','project.directory.choose',projectPermissionCode(e as BusinessError|undefined));
      throw Error('project picker');
    }
  }
  async retain(uri:string):Promise<boolean>{
    const selected=this.picked;
    this.picked='';
    const policies=this.policy(uri);
    let fresh=false;
    try{
      if(!await this.granted(policies)){
        if(selected!==uri)throw Error('project directory revoked');
        await completed(fileShare.persistPermission(policies));
        fresh=true;
      }
      await completed(fileShare.activatePermission(policies));
      const stat=await fs.lstat(uri);
      if(!stat.isDirectory()||stat.isSymbolicLink())throw Error('project directory');
      return fresh;
    }catch(e){
      if(fresh)await this.release(uri).catch(()=>{});
      this.diagnostics.record('storage','project.directory.retain',projectPermissionCode(e as BusinessError|undefined));
      throw Error('project permission');
    }
  }
  async release(uri:string):Promise<void>{
    const policies=this.policy(uri);
    if(this.picked===uri)this.picked='';
    let failed=false;
    try{
      try{await completed(fileShare.deactivatePermission(policies));}
      catch(e){
        failed=true;
        this.diagnostics.record('storage','project.directory.deactivate',projectPermissionCode(e as BusinessError|undefined));
      }
    }finally{
      // Active and persisted grants are independent. Always try both, even
      // when deactivation throws before returning a promise.
      try{await completed(fileShare.revokePermission(policies));}
      catch(e){
        failed=true;
        this.diagnostics.record('storage','project.directory.revoke',projectPermissionCode(e as BusinessError|undefined));
      }
    }
    if(failed)throw Error('project permission');
  }
  // ReferenceCatalog.kt @ 263f2bc56. Recheck the persisted grant and every
  // ancestor on each open. A path recovered from a backup cannot grant access.
  private async activateReferenceRoot(uri:string):Promise<void>{
    const policies=this.policy(uri);
    if(!await this.granted(policies))throw Error('project directory revoked');
    await completed(fileShare.activatePermission(policies));
    const root=await fs.lstat(uri);
    if(!root.isDirectory()||root.isSymbolicLink())throw Error('project directory');
  }
  private async referenceFile(uri:string,target:string):Promise<fs.File>{
    if(!projectRelativePath(uri,target))throw Error('project file');
    const names=target.slice(uri.length+1).split('/');
    let parent=uri;
    for(let i=0;i<names.length-1;i++){
      parent+='/'+names[i];
      const entry=await fs.lstat(parent);
      if(!entry.isDirectory()||entry.isSymbolicLink())throw Error('project folder');
    }
    const before=await fs.lstat(target);
    if(!before.isFile()||before.isSymbolicLink())throw Error('project file');
    const file=await fs.open(target,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const current=await fs.stat(file.fd);
      if(!current.isFile()||current.ino!==before.ino)throw Error('project changed');
      return file;
    }catch(_){await fs.close(file);throw Error('project file');}
  }
  async readable(uri:string,target:string):Promise<boolean>{
    try{
      await this.activateReferenceRoot(uri);
      await fs.close(await this.referenceFile(uri,target));
      return true;
    }catch(_){return false;}
  }
  async files(uri:string,active:()=>boolean):Promise<string[]>{
    await this.activateReferenceRoot(uri);
    const paths:string[]=[],directories:string[]=[uri];
    while(directories.length&&active()){
      const directory=directories.pop()!;
      let names:string[];
      try{names=await fs.listFile(directory,{recursion:false});}catch(_){continue;}
      const entries:string[]=[];
      for(const name of names){
        if(!active())return [];
        if(!name||name==='.git'||name==='.'||name==='..'||/[\/\\\x00-\x1F]/.test(name))continue;
        const target=directory+'/'+encodeURIComponent(name);
        try{
          const entry=await fs.lstat(target);
          if(entry.isSymbolicLink())continue;
          if(entry.isDirectory())entries.push(target);
          else if(entry.isFile()){
            await fs.close(await this.referenceFile(uri,target));
            paths.push(target);
          }
        }catch(_){continue;}
      }
      for(let index=entries.length-1;index>=0;index--)directories.push(entries[index]);
    }
    return paths;
  }
  async preview(uri:string,target:string):Promise<string|null>{
    try{
      await this.activateReferenceRoot(uri);
      const file=await this.referenceFile(uri,target);
      try{
        const data=new ArrayBuffer(32768*4);
        const read=await fs.read(file.fd,data);
        if(!Number.isSafeInteger(read)||read<0||read>data.byteLength)return null;
        const text=util.TextDecoder.create('utf-8').decodeToString(new Uint8Array(data,0,read))
          .slice(0,32768).replace(/[\ud800-\udbff]$/,'');
        return !text.trim()||text.includes('\0')?target:text;
      }finally{await fs.close(file);}
    }catch(_){return null;}
  }
  private async read(uri:string,name:string):Promise<ProjectGuide|null>{
    const target=uri+'/'+name;
    const before=await fs.lstat(target);
    if(!before.isFile()||before.isSymbolicLink())throw Error('project guide');
    const file=await fs.open(target,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const current=await fs.stat(file.fd);
      if(!current.isFile()||current.ino!==before.ino)throw Error('project guide');
      if(!Number.isSafeInteger(current.size)||current.size<0)throw Error('project guide size');
      const size=Math.min(current.size,projectGuideBytes);
      if(!size)return null;
      const data=new Uint8Array(size);
      let pos=0;
      while(pos<size){
        const part=new ArrayBuffer(size-pos);
        const read=await fs.read(file.fd,part);
        if(!Number.isSafeInteger(read)||read<=0||read>part.byteLength)throw Error('project guide incomplete');
        data.set(new Uint8Array(part,0,read),pos);pos+=read;
      }
      return projectGuide(name,util.TextDecoder.create('utf-8').decodeToString(data.subarray(0,pos)),current.size>size);
    }finally{await fs.close(file);}
  }
  async load(uri:string):Promise<ProjectGuide|null>{
    try{
      const policies=this.policy(uri);
      if(!await this.granted(policies))throw Error('project directory revoked');
      await completed(fileShare.activatePermission(policies));
      const root=await fs.lstat(uri);
      if(!root.isDirectory()||root.isSymbolicLink())throw Error('project directory');
      for(const name of projectGuideCandidates){
        try{return await this.read(uri,name);}
        catch(e){if((e as BusinessError|undefined)?.code!==13900002)throw Error('project guide read');}
      }
      return null;
    }catch(e){
      this.diagnostics.record('storage','project.directory.guide',projectPermissionCode(e as BusinessError|undefined));
      throw Error('project guide unavailable');
    }
  }
}
