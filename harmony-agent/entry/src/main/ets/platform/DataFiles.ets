import { utf8Bytes } from './Utf8';
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { characterPngPayload } from '../core/extensions';

function validSelection(uris:string[]):boolean{
  if(uris.length!==1||typeof uris[0]!=='string')return false;
  const uri=uris[0];
  return uri.trim()===uri&&!/[\x00-\x1f]/.test(uri)&&/^(file|content|datashare):\/\/\S/.test(uri);
}
export async function chooseData(context:common.UIAbilityContext,limit:number,rolePng=false):Promise<string>{
  const uris=await new picker.DocumentViewPicker(context).select({maxSelectNumber:1});
  if(!uris.length)return '';
  if(!validSelection(uris))throw Error('invalid document selection');
  const file=await fs.open(uris[0],fs.OpenMode.READ_ONLY);
  try{
    const size=(await fs.stat(file.fd)).size;
    if(size>limit)throw new Error('所选文件超过导入限制');
    if(!Number.isSafeInteger(size)||size<=0)throw Error('empty document');
    const bytes=new Uint8Array(size);
    let at=0;
    while(at<size){
      const buffer=new ArrayBuffer(size-at);
      const n=await fs.read(file.fd,buffer,{offset:at});
      if(!Number.isInteger(n)||n<=0||n>buffer.byteLength)throw new Error('所选文件读取不完整');
      bytes.set(new Uint8Array(buffer,0,n),at);
      at+=n;
    }
    if((await fs.stat(file.fd)).size!==size)throw Error('document changed during import');
    if(rolePng&&bytes[0]===137){
      const encoded=characterPngPayload(bytes);
      return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(new util.Base64Helper().decodeSync(encoded));
    }
    return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);
  }finally{await fs.close(file);}
}

export async function saveData(context:common.UIAbilityContext,name:string,text:string):Promise<boolean>{
  return saveBinary(context,name,utf8Bytes(text));
}

export async function saveBinary(context:common.UIAbilityContext,name:string,bytes:Uint8Array):Promise<boolean>{
  if(!bytes.byteLength)throw Error('empty export');
  const uris=await new picker.DocumentViewPicker(context).save({newFileNames:[name]});
  if(!uris.length)return false;
  if(!validSelection(uris))throw Error('invalid export destination');
  const file=await fs.open(uris[0],fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
  try{
    let at=0;
    const end=bytes.byteOffset+bytes.byteLength;
    while(at<bytes.byteLength){
      const part=bytes.buffer.slice(bytes.byteOffset+at,end);
      const n=await fs.write(file.fd,part);
      if(!Number.isInteger(n)||n<=0||n>part.byteLength)throw new Error('导出未完整写入');
      at+=n;
    }
    await fs.fsync(file.fd);
    const written=await fs.stat(file.fd);
    if(!written.isFile()||written.size!==bytes.byteLength)throw Error('export size mismatch');
    return true;
  }finally{await fs.close(file);}
}
