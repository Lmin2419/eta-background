// Explicit file selection only. Limits match DesktopChatScreen.kt and sessions.prompt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { picker,fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { DesktopUpload } from '../core/pang/desktop/desktopBranches';


import { DesktopInput,DesktopUploadPort,readDesktopSelection } from '../core/pang/desktop/desktopUpload';

export function chooseDesktopUploads(context:common.UIAbilityContext,existing:DesktopUpload[]):Promise<DesktopUpload[]>{
  const port:DesktopUploadPort={
    select:async(limit:number):Promise<string[]>=>{
      const options=new picker.DocumentSelectOptions();
      options.maxSelectNumber=limit;
      return new picker.DocumentViewPicker(context).select(options);
    },
    open:async(uri:string):Promise<DesktopInput>=>{
      const name=new fileUri.FileUri(uri).name;
      const input=await fs.open(uri,fs.OpenMode.READ_ONLY);
      const reader:DesktopInput={
        name:name,
        size:async():Promise<number>=>(await fs.stat(input.fd)).size,
        read:(buffer:ArrayBuffer,offset:number):Promise<number>=>fs.read(input.fd,buffer,{offset}),
        close:():Promise<void>=>fs.close(input)
      };
      return reader;
    },
    base64:(bytes:Uint8Array):Promise<string>=>new util.Base64Helper().encodeToString(bytes)
  };
  return readDesktopSelection(port,existing);
}
