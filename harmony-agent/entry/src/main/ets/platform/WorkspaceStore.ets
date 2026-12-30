// Harmony adapter for WorkspaceFileStore.kt and LocalFileToolBackend.kt @ bc970716.
import { utf8Bytes } from './Utf8';
import { fileIo as fs, fileUri, picker } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import {
  WORKSPACE_EDIT_BYTES, WorkspaceBackend, WorkspaceFile, safeWorkspaceName, workspaceImportName
} from '../core/workspace';

export class WorkspaceStore implements WorkspaceBackend {
  private root:string;

  constructor(filesDir:string){
    this.root=filesDir.trim()?filesDir+'/workspace':'';
  }

  // Opening the chat must not depend on the workspace being available.
  // Recheck on each operation so a transient folder error can be retried.
  private ensureRoot():void{
    try{
      if(!this.root)throw Error('Missing application files directory');
      if(!fs.accessSync(this.root))fs.mkdirSync(this.root,true);
    }catch(_){ throw new Error('Workspace directory unavailable'); }
  }

  private path(name:string):string{
    const label=safeWorkspaceName(name);
    this.ensureRoot();
    return this.root+'/'+label;
  }

  private validUri(uri:string):boolean{
    return typeof uri==='string'&&/^file:\/\/[^?#\u0000-\u0020]+$/i.test(uri);
  }

  private length(fd:number):number{
    const stat=fs.statSync(fd);
    if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<0)throw Error('Invalid file');
    return stat.size;
  }

  async list():Promise<WorkspaceFile[]>{
    const files:WorkspaceFile[]=[];
    try{
      this.ensureRoot();
      for(const name of fs.listFileSync(this.root)){
        if(name.startsWith('.'))continue;
        const stat=fs.statSync(this.root+'/'+safeWorkspaceName(name));
        if(!Number.isSafeInteger(stat.size)||stat.size<0)throw Error('Invalid file size');
        if(stat.isFile())files.push({name,size:stat.size,
          modifiedAt:stat.mtimeNs===undefined?stat.mtime*1000:Number(stat.mtimeNs)/1000000});
      }
    }catch(_){ throw new Error('Cannot read workspace directory'); }
    return files.sort((a:WorkspaceFile,b:WorkspaceFile):number=>b.modifiedAt-a.modifiedAt);
  }

  async read(name:string):Promise<string>{
    const path=this.path(name);
    if(/\.(png|jpg|jpeg|webp|gif|pdf|zip)$/i.test(name))throw new Error('这是二进制附件，请通过附件预览或对应工具读取');
    let size:number;
    try{
      const stat=fs.statSync(path);
      if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<0)throw Error('Invalid text file');
      size=stat.size;
    }catch(_){throw new Error('Cannot inspect workspace file');}
    if(size===0)return '';
    if(size>WORKSPACE_EDIT_BYTES)throw new Error('文件超过文本读取上限，请缩小内容');
    try{return fs.readTextSync(path);}catch(_){throw new Error('Cannot read workspace text');}
  }

  private discard(temporary:string):void {
    try{
      if(fs.accessSync(temporary))fs.unlinkSync(temporary);
    }catch(_){
      // A cleanup failure must not hide the original error or expose a path.
      console.warn('Could not discard an unfinished workspace file');
    }
  }

  async write(name:string,text:string):Promise<void>{
    const path=this.path(name);
    const bytes=utf8Bytes(text);
    if(bytes.byteLength>WORKSPACE_EDIT_BYTES)throw new Error('文本文件超过 512 KiB');
    const temp=this.root+'/.write-'+util.generateRandomUUID();
    try{
      const fd=fs.openSync(temp,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
      try{
        let offset=0;
        while(offset<bytes.length){
          const n=fs.writeSync(fd.fd,bytes.buffer.slice(bytes.byteOffset+offset,bytes.byteOffset+bytes.byteLength));
          if(!Number.isSafeInteger(n)||n<=0||n>bytes.byteLength-offset)throw new Error('Incomplete write');
          offset+=n;
        }
        fs.fsyncSync(fd.fd);
        if(this.length(fd.fd)!==bytes.byteLength)throw Error('Incomplete write');
      }finally{fs.closeSync(fd);}
      fs.renameSync(temp,path);
    }catch(_){
      this.discard(temp);
      throw new Error('文件写入未完成');
    }
  }

  async remove(name:string):Promise<void>{
    const path=this.path(name);
    try{fs.unlinkSync(path);}catch(_){throw new Error('Cannot remove workspace file');}
  }

  async importFiles(context:common.UIAbilityContext):Promise<string[]>{
    const names:string[]=[];
    try{
      const uris=await new picker.DocumentViewPicker(context).select();
      if(!Array.isArray(uris)||uris.some((uri:string)=>!this.validUri(uri)))throw Error('Invalid selection');
      if(uris.length===0)return names;
      const used=new Set<string>((await this.list()).map((item:WorkspaceFile):string=>item.name));
      for(const uri of uris){
        const name=workspaceImportName(new fileUri.FileUri(uri).name,used,util.generateRandomUUID().slice(0,8));
        const destination=this.path(name);
        const temporary=this.root+'/.import-'+util.generateRandomUUID();
        try{
          const source=fs.openSync(uri,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
          try{
            const size=this.length(source.fd);
            const file=fs.openSync(temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
            try{
              if(size>0)await fs.copyFile(source.fd,file.fd);
              fs.fsyncSync(file.fd);
              if(this.length(file.fd)!==size||this.length(source.fd)!==size)throw new Error('Incomplete copy');
            }finally{fs.closeSync(file);}
          }finally{fs.closeSync(source);}
          // The chat tool could have created this name while copyFile was pending.
          if(fs.accessSync(destination))throw new Error('Name in use');
          fs.renameSync(temporary,destination);
          names.push(name);
          used.add(name);
        }catch(error){
          this.discard(temporary);
          throw error as Error;
        }
      }
    }catch(_){throw new Error('Workspace import failed');}
    return names;
  }

  async exportFile(context:common.UIAbilityContext,name:string):Promise<boolean>{
    // Hold the selected inode while the system picker is open. An assistant
    // replacing a file in the meantime must not silently change the export.
    const path=this.path(name);
    try{
      const source=fs.openSync(path,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        const size=this.length(source.fd);
        const uris=await new picker.DocumentViewPicker(context).save({newFileNames:[name]});
        if(!Array.isArray(uris))throw Error('Invalid selection');
        if(!uris.length)return false;
        if(uris.length!==1||!this.validUri(uris[0])||uris[0]===fileUri.getUriFromPath(path))throw Error('Invalid destination');
        const target=fs.openSync(uris[0],fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
        try{
          if(size>0)fs.copyFileSync(source.fd,target.fd);
          fs.fsyncSync(target.fd);
          if(this.length(target.fd)!==size||this.length(source.fd)!==size)throw new Error('Incomplete export');
        }finally{fs.closeSync(target);}
        return true;
      }finally{fs.closeSync(source);}
    }catch(_){throw new Error('Workspace export failed');}
  }
}
