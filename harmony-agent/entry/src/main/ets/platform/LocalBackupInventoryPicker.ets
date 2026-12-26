// User-selected local backup inventory only. Public DocumentViewPicker, read-only FD.
// No write, restore, archive expansion, password or path extraction.
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { BackupInventoryResult, BACKUP_PREVIEW_MAX_BYTES, backupContainer, inspectBackupJson } from '../core/import/backupInventory';

function readSelectedBytes(fd:number,bytes:Uint8Array,start:number,length:number,stillCurrent:()=>boolean):boolean{
  let at=start;
  while(at<length){
    if(!stillCurrent())return false;
    const buffer=new ArrayBuffer(Math.min(length-at,65536));
    const count=fs.readSync(fd,buffer,{offset:at});
    if(count<=0||count>buffer.byteLength)throw Error('Invalid selected backup read');
    bytes.set(new Uint8Array(buffer,0,count),at);at+=count;
  }
  return stillCurrent();
}
export async function chooseLocalBackupInventory(context:common.UIAbilityContext,stillCurrent:()=>boolean):Promise<BackupInventoryResult|null>{
  try{
    const options=new picker.DocumentSelectOptions();options.maxSelectNumber=1;
    // Encrypted PANG backups share the .json suffix; archives are recognized without expansion.
    options.fileSuffixFilters=['.json','.zip','.eta-backup'];
    const selected=await new picker.DocumentViewPicker(context).select(options);
    if(!stillCurrent()||selected.length===0)return null;
    if(selected.length!==1||!/^file:\/\/docs\/[^?#\u0000-\u0020]+$/i.test(selected[0]))return {status:'invalid'};
    const file=fs.openSync(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const stat=fs.statSync(file.fd),size=stat.size;
      if(!stat.isFile()||!Number.isSafeInteger(size)||size<=0)return {status:'invalid'};
      const prefix=new Uint8Array(Math.min(size,8));
      if(!readSelectedBytes(file.fd,prefix,0,prefix.length,stillCurrent))return null;
      const format=backupContainer(prefix);
      if(format==='encrypted'||format==='archive')return {status:format};
      if(size>BACKUP_PREVIEW_MAX_BYTES)return {status:'too-large'};
      const bytes=new Uint8Array(size);bytes.set(prefix);
      if(!readSelectedBytes(file.fd,bytes,prefix.length,size,stillCurrent))return null;
      if(fs.statSync(file.fd).size!==size)return {status:'invalid'};
      if(!stillCurrent())return null;
      return inspectBackupJson(util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes));
    }finally{fs.closeSync(file);}
  }catch(_){return {status:'invalid'};}
}
