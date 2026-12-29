// Ported from DesktopChatScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopUpload,desktopFileBytes,desktopFileCount,filesAllowed } from './desktopBranches';

export interface DesktopInput {
  name:string;
  size:()=>Promise<number>;
  read:(buffer:ArrayBuffer,offset:number)=>Promise<number>;
  close:()=>Promise<void>;
}
export interface DesktopUploadPort {
  select:(limit:number)=>Promise<string[]>;
  open:(uri:string)=>Promise<DesktopInput>;
  base64:(bytes:Uint8Array)=>Promise<string>;
}
export type UploadIssue='denied'|'empty'|'changed'|'large'|'failed';
export function uploadIssue(error:unknown):UploadIssue{
  const code=(error as {code?:number}|undefined)?.code;
  if(code===201||code===13900001||code===13900012)return 'denied';
  if(code===13900002)return 'changed';
  if(error instanceof Error){
    switch(error.message){
      case 'empty':return 'empty';
      case 'changed':return 'changed';
      case 'large':return 'large';
    }
  }
  return 'failed';
}

// All-or-nothing. The existing draft stays intact if a picker is dismissed,
// access is revoked or a later file changes during a multi-file read.
export async function readDesktopSelection(port:DesktopUploadPort,existing:DesktopUpload[]):Promise<DesktopUpload[]>{
  const limit=desktopFileCount-existing.length;
  if(limit<=0)return [];
  const selected=await port.select(limit);
  if(!selected.length)return [];
  if(selected.length>limit)throw Error('selection');
  const files:DesktopUpload[]=[];
  let size=existing.reduce((sum,file)=>sum+file.data.length,0);
  for(const uri of selected){
    if(!uri)throw Error('selection');
    const input=await port.open(uri);
    try{
      const count=await input.size();
      if(count===0)throw Error('empty');
      if(!Number.isSafeInteger(count)||count<0)throw Error('size');
      size+=Math.ceil(count/3)*4;
      if(size>desktopFileBytes)throw Error('large');
      const bytes=new Uint8Array(count);
      let offset=0;
      while(offset<count){
        const buffer=new ArrayBuffer(Math.min(256*1024,count-offset));
        const length=await input.read(buffer,offset);
        if(!Number.isSafeInteger(length)||length<=0||length>buffer.byteLength)throw Error('changed');
        bytes.set(new Uint8Array(buffer,0,length),offset);offset+=length;
      }
      if(await input.size()!==count)throw Error('changed');
      const data=await port.base64(bytes);
      if(data.length!==Math.ceil(count/3)*4)throw Error('encoding');
      files.push({name:input.name||'file',data});
    }finally{await input.close();}
  }
  if(!filesAllowed(existing.concat(files)))throw Error('selection');
  return files;
}
