// Private spool and asset transfer for EtaBackupJsonStreams and CharacterBackupData @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { attachmentAlias } from '../core/pang/media/attachmentKeys';
import { MAX_DOCUMENT_BYTES } from '../core/pang/media/chatAttachments';
import { BackupMedia } from '../core/pang/data/androidBackup';
import { BackupJournal } from '../core/pang/data/streamingRestore';

export async function readBackupSpan(fd:number,offset:number,size:number):Promise<Uint8Array>{
  const result=new Uint8Array(size);
  let at=0;
  while(at<size){
    const chunk=at===0?result.buffer:new ArrayBuffer(size-at);
    const n=await fs.read(fd,chunk,{offset:offset+at});
    if(n<=0||at+n>size)throw Error('BACKUP_READ');
    if(at>0)result.set(new Uint8Array(chunk,0,n),at);
    at+=n;
  }
  return result;
}

async function appendBytes(fd:number,data:Uint8Array):Promise<void>{
  let at=0;
  while(at<data.length){
    const n=await fs.write(fd,data.buffer.slice(data.byteOffset+at,data.byteOffset+data.length));
    if(n<=0)throw Error('BACKUP_WRITE');
    at+=n;
  }
}

/** Unlink on open: the system releases the scratch file even on process death.
 * All writes finish before the first random read. No provider headers on disk. */
export class PrivateBackupJournal implements BackupJournal {
  private file:fs.File;
  private offsets:number[]=[0];
  private encoder:util.TextEncoder=new util.TextEncoder();
  private decoder:util.TextDecoder=util.TextDecoder.create('utf-8',{fatal:true});
  private constructor(file:fs.File){this.file=file;}
  static async create(context:common.UIAbilityContext):Promise<PrivateBackupJournal>{
    const path=context.cacheDir+'/'+util.generateRandomUUID()+'.tmp';
    const file=await fs.open(path,fs.OpenMode.CREATE|fs.OpenMode.READ_WRITE|fs.OpenMode.NOFOLLOW);
    try{
      await fs.unlink(path);
      return new PrivateBackupJournal(file);
    }catch(error){await fs.close(file);throw error;}
  }
  async put(raw:string):Promise<number>{
    const encoded=this.encoder.encodeInto(raw);
    const index=this.offsets.length-1;
    await appendBytes(this.file.fd,encoded);
    this.offsets.push(this.offsets[index]+encoded.length);
    return index;
  }
  async get(index:number):Promise<string>{
    if(index<0||index+1>=this.offsets.length)throw Error('BACKUP_READ');
    const start=this.offsets[index];
    return this.decoder.decodeToString(await readBackupSpan(this.file.fd,start,this.offsets[index+1]-start));
  }
  async close():Promise<void>{await fs.close(this.file);}
}

class PrivateFile {
  folder:string;
  temporary:string;
  finalPath:string;
  moved:boolean=false;
  constructor(context:common.UIAbilityContext,owner:string,key:string){
    if(!/^[A-Za-z0-9_-]{1,133}$/.test(owner))throw Error('BACKUP_OWNER');
    this.folder=context.filesDir+'/chat-attachments/'+owner;
    this.finalPath=this.folder+'/'+attachmentAlias(key);
    this.temporary=context.cacheDir+'/'+util.generateRandomUUID()+'.tmp';
  }
}

export class PrivateBackupMedia implements BackupMedia {
  private context:common.UIAbilityContext;
  private files:PrivateFile[]=[];
  constructor(context:common.UIAbilityContext){this.context=context;}
  async stage(owner:string,key:string,base64:string,avatar:boolean):Promise<boolean>{
    let bytes:Uint8Array;
    try{
      bytes=await new util.Base64Helper().decode(base64);
      if(bytes.length>(avatar?32*1024*1024:MAX_DOCUMENT_BYTES))return false;
      const source=image.createImageSource(bytes.buffer);
      try{
        const size=(await source.getImageInfo()).size;
        if(!size.width||!size.height)return false;
      }finally{await source.release();}
    }catch(_){return false;}
    const entry=new PrivateFile(this.context,owner,key);
    const file=await fs.open(entry.temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW);
    this.files.push(entry);
    try{
      await appendBytes(file.fd,bytes);
      await fs.fsync(file.fd);
      if((await fs.stat(file.fd)).size!==bytes.length)throw Error('BACKUP_WRITE');
    }finally{await fs.close(file);}
    return true;
  }
  async publish():Promise<void>{
    for(const entry of this.files){
      if(!await fs.access(entry.folder))await fs.mkdir(entry.folder,true);
      if(await fs.access(entry.finalPath))throw Error('BACKUP_COLLISION');
      await fs.rename(entry.temporary,entry.finalPath);
      entry.moved=true;
    }
  }
  installed():void{this.files=[];}
  async discard():Promise<void>{
    let failed=false;
    for(const entry of this.files){
      const path=entry.moved?entry.finalPath:entry.temporary;
      try{if(await fs.access(path))await fs.unlink(path);}catch(_){failed=true;}
    }
    this.files=[];
    if(failed)throw Error('BACKUP_CLEANUP_FAILED');
  }
}
