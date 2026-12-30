// User-selected local backup inventory only. Public DocumentViewPicker, read-only FD.
// No write, restore, archive expansion, password or path extraction.
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { backupFileSuffixes } from '../core/pang/data/backupFile';
import { inspectAndroidInventory } from '../core/import/streamBackupInventory';
import { BackupInventoryResult, BACKUP_PREVIEW_MAX_BYTES, backupContainer, inspectBackupJson } from '../core/import/backupInventory';

async function readSelectedBytes(fd:number,start:number,length:number,stillCurrent:()=>boolean):Promise<Uint8Array>{
  const bytes=new Uint8Array(length);
  let at=0;
  while(at<length){
    if(!stillCurrent())throw Error('CANCELLED');
    const buffer=new ArrayBuffer(Math.min(length-at,65536));
    const count=await fs.read(fd,buffer,{offset:start+at});
    if(!Number.isSafeInteger(count)||count<=0||count>buffer.byteLength)throw Error('Invalid selected backup read');
    bytes.set(new Uint8Array(buffer,0,count),at);at+=count;
  }
  return bytes;
}
export async function chooseLocalBackupInventory(context:common.UIAbilityContext,stillCurrent:()=>boolean):Promise<BackupInventoryResult|null>{
  try{
    if(!stillCurrent())return null;
    const options=new picker.DocumentSelectOptions();options.maxSelectNumber=1;
    options.fileSuffixFilters=backupFileSuffixes().concat('.zip');
    const selected=await new picker.DocumentViewPicker(context).select(options);
    if(!stillCurrent()||selected.length===0)return null;
    if(selected.length!==1||!/^file:\/\/docs\/[^?#\u0000-\u0020]+$/i.test(selected[0]))return {status:'invalid'};
    const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const stat=await fs.stat(file.fd),size=stat.size;
      if(!stat.isFile()||!Number.isSafeInteger(size)||size<=0)return {status:'invalid'};
      const read=(offset:number,length:number):Promise<Uint8Array>=>readSelectedBytes(file.fd,offset,length,stillCurrent);
      const format=backupContainer(await read(0,Math.min(size,8)));
      if(!stillCurrent())return null;
      if(format==='encrypted'||format==='archive'){
        const after=await fs.stat(file.fd);
        if(!stillCurrent())return null;
        if(!after.isFile()||after.ino!==stat.ino||after.size!==size||after.mtime!==stat.mtime)return {status:'invalid'};
        return {status:format};
      }
      const decoder=util.TextDecoder.create('utf-8',{fatal:true});
      let result=await inspectAndroidInventory({length:size,read:read},
        (bytes:Uint8Array,more:boolean):string=>decoder.decodeToString(bytes,{stream:more}),stillCurrent);
      if(!stillCurrent())return null;
      // A 0.9 Harmony snapshot has a nested conversations object, not Android's array.
      // Keep its own validation and workspace checks; never override a rejected Android file.
      if(result?.status==='invalid'&&size<=BACKUP_PREVIEW_MAX_BYTES){
        const legacy=inspectBackupJson(util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(await read(0,size)));
        if(legacy.status==='metadata'&&legacy.source==='harmony')result=legacy;
      }
      const after=await fs.stat(file.fd);
      if(!stillCurrent())return null;
      if(!after.isFile()||after.ino!==stat.ino||after.size!==size||after.mtime!==stat.mtime)return {status:'invalid'};
      return result;
    }finally{await fs.close(file);}
  }catch(_){return stillCurrent()?{status:'invalid'}:null;}
}
