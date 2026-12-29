// Explicit file selection only. Limits match DesktopChatScreen.kt and sessions.prompt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { picker,fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { DesktopUpload,desktopFileBytes,desktopFileCount } from '../core/pang/desktop/desktopBranches';

export async function chooseDesktopUploads(context:common.UIAbilityContext,existing:DesktopUpload[]):Promise<DesktopUpload[]>{
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=desktopFileCount-existing.length;
  if(options.maxSelectNumber<=0)return [];
  const selected=await new picker.DocumentViewPicker(context).select(options);
  const files:DesktopUpload[]=[];
  let size=existing.reduce((sum:number,file:DesktopUpload)=>sum+file.data.length,0);
  for(const uri of selected){
    const input=await fs.open(uri,fs.OpenMode.READ_ONLY);
    try{
      const count=(await fs.stat(input.fd)).size;
      if(!count)throw Error('empty');
      size+=Math.ceil(count/3)*4;
      if(size>desktopFileBytes)throw Error('large');
      const bytes=new Uint8Array(count);
      let cursor=0;
      while(cursor<count){
        const chunk=new ArrayBuffer(Math.min(256*1024,count-cursor));
        const used=await fs.read(input.fd,chunk,{offset:cursor});
        if(!used)throw Error('incomplete');
        bytes.set(new Uint8Array(chunk,0,used),cursor);cursor+=used;
      }
      if((await fs.stat(input.fd)).size!==count)throw Error('changed');
      const data=await new util.Base64Helper().encodeToString(bytes);
      files.push({name:new fileUri.FileUri(uri).name||'file',data});
    }finally{await fs.close(input);}
  }
  return files;
}
