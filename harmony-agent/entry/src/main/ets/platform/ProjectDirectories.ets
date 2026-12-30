// Native adapter for ProjectEditorSheet.kt and ProjectRunContext.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { fileIo as fs, fileShare, picker } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { DiagnosticLog } from '../core/diagnostics';
import { ProjectDirectory, ProjectGuide, projectGuide, projectGuideBytes, projectGuideCandidates, projectUri } from '../core/pang/library/projectDirectory';

export class ProjectDirectories implements ProjectDirectory {
  private context:common.UIAbilityContext;
  private diagnostics:DiagnosticLog;
  private picked:string='';
  constructor(context:common.UIAbilityContext,diagnostics:DiagnosticLog){
    this.context=context;this.diagnostics=diagnostics;
  }
  // A failed picker or grant lookup can reject without a BusinessError.
  // Never echo paths, arbitrary payloads or messages into diagnostics.
  private failureCode(error:BusinessError):string{
    try{
      const code=error?.code;
      if(typeof code==='number'&&Number.isSafeInteger(code))return String(code);
    }catch(_){}
    return '';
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
        }catch(e){this.diagnostics.record('storage','project.directory.initial',this.failureCode(e as BusinessError));}
      }
      const uris=await new picker.DocumentViewPicker(this.context).select(options);
      if(!uris?.length)return '';
      if(!Array.isArray(uris)||uris.length!==1||!uris[0])throw Error('project picker');
      this.picked=projectUri(uris[0].replace(/\/+$/,''));
      if(!this.picked)throw Error('project picker');
      return this.picked;
    }catch(e){
      this.diagnostics.record('storage','project.directory.choose',this.failureCode(e as BusinessError));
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
        await fileShare.persistPermission(policies);
        fresh=true;
      }
      await fileShare.activatePermission(policies);
      const stat=await fs.lstat(uri);
      if(!stat.isDirectory()||stat.isSymbolicLink())throw Error('project directory');
      return fresh;
    }catch(e){
      if(fresh)await this.release(uri).catch(()=>{});
      this.diagnostics.record('storage','project.directory.retain',this.failureCode(e as BusinessError));
      throw Error('project permission');
    }
  }
  async release(uri:string):Promise<void>{
    const policies=this.policy(uri);
    if(this.picked===uri)this.picked='';
    try{
      await fileShare.deactivatePermission(policies).catch(()=>{});
      await fileShare.revokePermission(policies);
    }catch(e){
      this.diagnostics.record('storage','project.directory.revoke',this.failureCode(e as BusinessError));
      throw Error('project permission');
    }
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
      await fileShare.activatePermission(policies);
      const root=await fs.lstat(uri);
      if(!root.isDirectory()||root.isSymbolicLink())throw Error('project directory');
      for(const name of projectGuideCandidates){
        try{return await this.read(uri,name);}
        catch(e){if(this.failureCode(e as BusinessError)!=='13900002')throw Error('project guide read');}
      }
      return null;
    }catch(e){
      this.diagnostics.record('storage','project.directory.guide',this.failureCode(e as BusinessError));
      throw Error('project guide unavailable');
    }
  }
}
