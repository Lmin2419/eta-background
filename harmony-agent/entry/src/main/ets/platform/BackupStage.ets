// Private spool and asset transfer for EtaBackupJsonStreams and CharacterBackupData @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Bytes } from './Utf8';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { attachmentAlias } from '../core/pang/media/attachmentKeys';
import { MAX_DOCUMENT_BYTES } from '../core/pang/media/chatAttachments';
import { BackupSource, MAX_BACKUP_BYTES } from '../core/pang/data/backupEncryption';
import { MAX_AVATAR_BYTES, validAvatarPng } from '../core/pang/data/backupImage';
import { BackupMedia, BackupOutput } from '../core/pang/data/androidBackup';
import { backupFailure, storageFailure } from '../core/pang/data/backupFailure';
import { BackupJournal } from '../core/pang/data/streamingRestore';

export async function readBackupSpan(fd:number,offset:number,size:number):Promise<Uint8Array>{
  if(!Number.isSafeInteger(offset)||offset<0||!Number.isSafeInteger(size)||size<0||!Number.isSafeInteger(offset+size))throw Error('BACKUP_READ');
  const result=new Uint8Array(size);
  let at=0;
  while(at<size){
    const chunk=at===0?result.buffer:new ArrayBuffer(size-at);
    let n:number;
    try{n=await fs.read(fd,chunk,{offset:offset+at});}
    catch(error){
      if(backupFailure(error)==='space')throw error as Error;
      throw Error('BACKUP_READ');
    }
    if(!Number.isSafeInteger(n)||n<=0||at+n>size)throw Error('BACKUP_READ');
    if(at>0)result.set(new Uint8Array(chunk,0,n),at);
    at+=n;
  }
  return result;
}

export async function appendBytes(fd:number,data:Uint8Array,progress?:(count:number)=>void):Promise<void>{
  let at=0;
  while(at<data.length){
    let n:number;
    try{n=await fs.write(fd,data.buffer.slice(data.byteOffset+at,data.byteOffset+data.length));}
    catch(error){
      if(backupFailure(error)==='space')throw error as Error;
      throw Error('BACKUP_WRITE');
    }
    if(!Number.isSafeInteger(n)||n<=0||n>data.length-at)throw Error('BACKUP_WRITE');
    at+=n;
    progress?.(n);
  }
}

async function closeTemporary(file:fs.File):Promise<void>{
  try{await fs.close(file);}
  catch(error){throw storageFailure(error,'cleanup','close');}
}

async function temporaryFile(context:common.UIAbilityContext):Promise<fs.File>{
  const path=context.cacheDir+'/'+util.generateRandomUUID()+'.tmp';
  let file:fs.File;
  try{file=await fs.open(path,fs.OpenMode.CREATE|fs.OpenMode.READ_WRITE|fs.OpenMode.NOFOLLOW);}
  catch(error){throw storageFailure(error,'write','open temporary file');}
  try{
    await fs.unlink(path);
    return file;
  }catch(error){
    await closeTemporary(file);
    throw storageFailure(error,'cleanup','unlink temporary file');
  }
}

/** Unlink on open: the system releases the scratch file even on process death.
 * All writes finish before the first random read. No provider headers on disk. */
export class PrivateBackupJournal implements BackupJournal {
  private file:fs.File;
  private offsets:number[]=[0];
  private decoder:util.TextDecoder=util.TextDecoder.create('utf-8',{fatal:true});
  private constructor(file:fs.File){this.file=file;}
  static async create(context:common.UIAbilityContext):Promise<PrivateBackupJournal>{
    const file=await temporaryFile(context);
    try{return new PrivateBackupJournal(file);}
    catch(error){
      await closeTemporary(file);
      throw storageFailure(error,'write','prepare temporary file');
    }
  }
  async put(raw:string):Promise<number>{
    const encoded=utf8Bytes(raw);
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
  async close():Promise<void>{await closeTemporary(this.file);}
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

function validDimensions(size:image.Size):boolean{
  return Number.isSafeInteger(size.width)&&size.width>0&&Number.isSafeInteger(size.height)&&size.height>0;
}

export class PrivateBackupMedia implements BackupMedia {
  private context:common.UIAbilityContext;
  private files:PrivateFile[]=[];
  constructor(context:common.UIAbilityContext){this.context=context;}
  async stage(owner:string,key:string,base64:string,avatar:boolean):Promise<boolean>{
    let bytes:Uint8Array;
    let source:image.ImageSource|undefined;
    try{
      bytes=await new util.Base64Helper().decode(base64);
      if(!bytes.length||bytes.length>(avatar?MAX_AVATAR_BYTES:MAX_DOCUMENT_BYTES))return false;
      if(avatar&&!validAvatarPng(bytes))return false;
      // Base64 may return a view. Verify exactly the bytes later written to disk.
      const data=bytes.byteOffset===0&&bytes.byteLength===bytes.buffer.byteLength?bytes.buffer:
        bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength);
      source=image.createImageSource(data);
      const size=(await source.getImageInfo()).size;
      if(!validDimensions(size))return false;
    }catch(error){
      if(backupFailure(error)==='space')throw error as Error;
      return false;
    }
    finally{
      // A malformed image may be skipped. Resource failures must abort the import.
      if(source){
        try{await source.release();}
        catch(_){throw Error('BACKUP_CLEANUP_FAILED');}
      }
    }
    const entry=new PrivateFile(this.context,owner,key);
    let file:fs.File;
    try{file=await fs.open(entry.temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW);}
    catch(error){throw storageFailure(error,'write','stage image');}
    this.files.push(entry);
    try{
      await appendBytes(file.fd,bytes);
      await fs.fsync(file.fd);
      if((await fs.stat(file.fd)).size!==bytes.length)throw Error('BACKUP_WRITE');
    }catch(error){throw storageFailure(error,'write','flush image');}
    finally{await closeTemporary(file);}
    return true;
  }
  async publish():Promise<void>{
    for(const entry of this.files){
      try{
        if(!await fs.access(entry.folder))await fs.mkdir(entry.folder,true);
        if(await fs.access(entry.finalPath))throw Error('BACKUP_COLLISION');
        await fs.rename(entry.temporary,entry.finalPath);
        entry.moved=true;
      }catch(error){throw storageFailure(error,'write','publish image');}
    }
  }
  installed():void{this.files=[];}
  async discard():Promise<void>{
    const remaining:PrivateFile[]=[];
    for(const entry of this.files){
      const path=entry.moved?entry.finalPath:entry.temporary;
      try{if(await fs.access(path))await fs.unlink(path);}catch(_){remaining.push(entry);}
    }
    this.files=remaining;
    if(remaining.length)throw Error('BACKUP_CLEANUP_FAILED');
  }
}

/** Keep a private, unlinked staging file until validation and sizing finish.
 * The selected destination is still empty if rendering the export fails. */
export class PrivateBackupExport implements BackupOutput {
  private buffer:string='';
  private size:number=0;
  private file:fs.File;
  private context:common.UIAbilityContext;
  private constructor(context:common.UIAbilityContext,file:fs.File){this.context=context;this.file=file;}
  static async create(context:common.UIAbilityContext):Promise<PrivateBackupExport>{
    const file=await temporaryFile(context);
    try{return new PrivateBackupExport(context,file);}
    catch(error){
      await closeTemporary(file);
      throw storageFailure(error,'write','prepare temporary file');
    }
  }
  async write(fragment:string):Promise<void>{
    this.buffer+=fragment;
    if(this.buffer.length>=65536)await this.flush();
  }
  private async flush():Promise<void>{
    if(!this.buffer)return;
    const bytes=utf8Bytes(this.buffer);
    this.buffer='';
    try{
      this.size+=bytes.length;
      if(this.size>MAX_BACKUP_BYTES)throw Error('BACKUP_SIZE');
      await appendBytes(this.file.fd,bytes);
    }finally{bytes.fill(0);}
  }
  async source():Promise<BackupSource>{
    await this.flush();
    try{if((await fs.stat(this.file.fd)).size!==this.size)throw Error('BACKUP_WRITE');}
    catch(error){throw storageFailure(error,'write','verify temporary file');}
    const source:BackupSource={length:this.size,read:(at:number,size:number)=>readBackupSpan(this.file.fd,at,size)};
    return source;
  }
  async image(owner:string,key:string,avatar:boolean):Promise<string>{
    const entry=new PrivateFile(this.context,owner,key);
    try{
      const file=await fs.open(entry.finalPath,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      let bytes:Uint8Array;
      try{
        const stat=await fs.stat(file.fd);
        if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<=0||stat.size>MAX_DOCUMENT_BYTES)throw Error('BACKUP_IMAGE');
        bytes=await readBackupSpan(file.fd,0,stat.size);
        const after=await fs.stat(file.fd);
        if(after.size!==stat.size||after.mtime!==stat.mtime)throw Error('BACKUP_IMAGE');
      }finally{await fs.close(file);}
      const source=image.createImageSource(bytes.buffer);
      try{
        if(!validDimensions((await source.getImageInfo()).size))throw Error('BACKUP_IMAGE');
        const prefix=await new util.Base64Helper().encodeToString(bytes.slice(0,12));
        let mime=prefix.startsWith('iVBORw0KGgo')?'image/png':prefix.startsWith('/9j/')?'image/jpeg':
          prefix.startsWith('UklGR')?'image/webp':prefix.startsWith('R0lGOD')?'image/gif':'';
        if((avatar&&mime!=='image/png')||!['image/png','image/jpeg','image/webp','image/gif'].includes(mime)){
          const packer=image.createImagePacker();
          try{
            const pixels=await source.createPixelMap();
            try{
              const converted=await packer.packToData(pixels,{format:'image/png',quality:100});
              bytes=new Uint8Array(converted);mime='image/png';
            }finally{await pixels.release();}
          }finally{await packer.release();}
        }
        if(!bytes.length||bytes.length>(avatar?MAX_AVATAR_BYTES:MAX_DOCUMENT_BYTES))throw Error('BACKUP_IMAGE');
        if(avatar&&!validAvatarPng(bytes))throw Error('BACKUP_IMAGE');
        const encoded=await new util.Base64Helper().encodeToString(bytes);
        if(!encoded?.trim())throw Error('BACKUP_IMAGE');
        return avatar?encoded:'data:'+mime+';base64,'+encoded;
      }finally{await source.release();}
    }catch(error){
      if(backupFailure(error)==='space')throw error as Error;
      throw Error('BACKUP_IMAGE');
    }
  }
  async close():Promise<void>{await closeTemporary(this.file);}
}
