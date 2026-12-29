// Ported from ui/screens/permissions/EngineSmokeReportPreference.kt and ui/SettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs,picker } from '@kit.CoreFileKit';
import { utf8Bytes } from './Utf8';
import { maxEngineReportBytes,engineReport,EngineStep } from '../core/diagnostic/engineSmokeReport';

export async function readEngineReport(context:common.UIAbilityContext):Promise<EngineStep[]|undefined|null>{
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  const selected=await new picker.DocumentViewPicker(context).select(options);
  if(!selected.length)return null;
  if(selected.length!==1||!selected[0].startsWith('file://'))return undefined;
  const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW|fs.OpenMode.NONBLOCK);
  try{
    const st=await fs.stat(file.fd);
    if(!st.isFile()||!Number.isSafeInteger(st.size)||st.size>maxEngineReportBytes||st.size<=0)return undefined;
    const data=new Uint8Array(st.size);
    let offset=0;
    while(offset<st.size){
      const remaining=new ArrayBuffer(st.size-offset);
      const count=await fs.read(file.fd,remaining,{offset:offset});
      if(!Number.isSafeInteger(count)||count<=0||count>remaining.byteLength)return undefined;
      data.set(new Uint8Array(remaining,0,count),offset);
      offset+=count;
    }
    const after=await fs.stat(file.fd);
    if(!after.isFile()||st.ino!==after.ino||st.size!==after.size||
      st.mtime!==after.mtime||st.mtimeNs!==after.mtimeNs||
      st.ctime!==after.ctime||st.ctimeNs!==after.ctimeNs)return undefined;
    return engineReport(util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(data));
  }finally{await fs.close(file);}
}

export async function saveHealthFile(context:common.UIAbilityContext,report:string):Promise<boolean>{
  if(!report.trim())throw Error('empty diagnostic report');
  const data=utf8Bytes(report);
  if(!data.length)throw Error('empty encoded report');
  const options=new picker.DocumentSaveOptions();
  options.newFileNames=['pang-diagnostics-'+Date.now().toString()+'.json'];
  const selected=await new picker.DocumentViewPicker(context).save(options);
  if(!selected.length)return false;
  if(selected.length!==1||!selected[0].startsWith('file://'))throw Error('diagnostic destination');
  const file=await fs.open(selected[0],fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW|fs.OpenMode.NONBLOCK);
  try{
    const st=await fs.stat(file.fd);
    if(!st.isFile()||st.size!==0)throw Error('diagnostic destination is not empty');
    let offset=0;
    try{
      while(offset<data.length){
        const chunk=data.slice(offset);
        const count=await fs.write(file.fd,chunk.buffer,{offset:offset});
        if(!Number.isSafeInteger(count)||count<=0||count>chunk.length)throw Error('diagnostic write');
        offset+=count;
      }
      await fs.fsync(file.fd);
      if((await fs.stat(file.fd)).size!==data.length)throw Error('diagnostic size');
    }catch(error){
      await fs.truncate(file.fd,0);
      throw error as Error;
    }
  }finally{await fs.close(file);}
  return true;
}

// The preview entry provides an in-memory document selection, never a path.
export class EngineDocuments {
  static save:(context:common.UIAbilityContext,report:string)=>Promise<boolean>=saveHealthFile;
  static select:(context:common.UIAbilityContext)=>Promise<EngineStep[]|undefined|null>=readEngineReport;
}
