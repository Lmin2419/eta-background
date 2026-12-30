// DesktopBridge.kt sessions cache @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { DesktopRegistryPort } from '../core/pang/desktop/desktopRegistry';
import { utf8Bytes } from './Utf8';

async function removeCache(path:string):Promise<void>{
  try{await fs.unlink(path);}
  catch(error){if((error as BusinessError|undefined)?.code!==13900002)throw Error('cache');}
}

export class DesktopRegistryDevice implements DesktopRegistryPort {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private path():string{
    const root=this.context.cacheDir;
    if(!root||!root.startsWith('/')||root==='/')throw Error('cache');
    return root+'/desktop-sessions.json';
  }
  async read():Promise<string>{
    const path=this.path();
    try{
      const raw=await fs.readText(path);
      if(typeof raw!=='string')throw Error('cache');
      return raw;
    }catch(error){
      if((error as BusinessError|undefined)?.code===13900002)return '';
      throw Error('cache');
    }
  }
  async write(value:string):Promise<void>{
    const path=this.path(),temporary=path+'.tmp';
    const data=utf8Bytes(value);
    if(!data?.length)throw Error('cache');
    try{
      const file=await fs.open(temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
      try{
        let at=0;
        while(at<data.length){
          const n=await fs.write(file.fd,data.buffer.slice(data.byteOffset+at,data.byteOffset+data.length));
          if(!Number.isInteger(n)||n<=0||at+n>data.length)throw Error('cache');
          at+=n;
        }
        await fs.fsync(file.fd);
      }finally{await fs.close(file);}
      await fs.rename(temporary,path);
    }catch(_){
      try{await removeCache(temporary);}catch(_){/* reset retries removal before changing profiles */}
      throw Error('cache');
    }
  }
  async clear():Promise<void>{
    const path=this.path();
    try{await removeCache(path);}finally{await removeCache(path+'.tmp');}
  }
}
