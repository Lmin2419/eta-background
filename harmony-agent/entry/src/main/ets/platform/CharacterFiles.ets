// Ported from CharacterRepository.kt and CharacterQr.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs,fileUri,picker } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { utf8Bytes } from './Utf8';
import { CardEncoding } from '../core/pang/library/characterCodec';
import { CharacterImages } from '../core/pang/library/characterFiles';
import { AttachmentShelf } from '../core/pang/media/chatAttachments';
import { MAX_AVATAR_BYTES } from '../core/pang/data/backupImage';

export class NativeCardEncoding implements CardEncoding {
  utf8(value:string):Uint8Array{return utf8Bytes(value);}
  text(bytes:Uint8Array):string{return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);}
  base64(bytes:Uint8Array):string{return new util.Base64Helper().encodeToStringSync(bytes);}
  decode64(value:string):Uint8Array{return new util.Base64Helper().decodeSync(value);}
}
export async function readCardBytes(uri:string):Promise<Uint8Array>{
  if(!uri)throw Error('CARD_INVALID_DATA');
  const file=await fs.open(uri,fs.OpenMode.READ_ONLY);
  try{
    const stat=await fs.stat(file.fd);
    if(stat.size>MAX_AVATAR_BYTES)throw Error('CARD_TOO_LARGE');
    if(!Number.isSafeInteger(stat.size)||stat.size<=0)throw Error('CARD_INVALID_DATA');
    const bytes=new Uint8Array(stat.size);
    let offset=0;
    while(offset<bytes.length){
      const chunk=new ArrayBuffer(Math.min(bytes.length-offset,128*1024));
      const count=await fs.read(file.fd,chunk,{offset});
      if(!Number.isSafeInteger(count)||count<=0||count>chunk.byteLength)throw Error('CARD_INVALID_DATA');
      bytes.set(new Uint8Array(chunk,0,count),offset);offset+=count;
    }
    return bytes;
  }finally{await fs.close(file);}
}
export async function chooseCharacterFile(context:common.UIAbilityContext):Promise<Uint8Array|undefined>{
  const selected=await new picker.DocumentViewPicker(context).select({maxSelectNumber:1});
  if(!selected?.length)return undefined;
  if(selected.length!==1)throw Error('CARD_INVALID_DATA');
  return await readCardBytes(selected[0]);
}
export class CharacterPictures implements CharacterImages{
  private context:common.UIAbilityContext;
  private shelf:AttachmentShelf|undefined;
  constructor(context:common.UIAbilityContext,shelf:AttachmentShelf|undefined){
    this.context=context;this.shelf=shelf;
  }
  async store(id:string,png:Uint8Array):Promise<string>{
    const shelf=this.shelf;
    if(!shelf?.receive||!png.length)throw Error('CARD_INVALID_PNG');
    const path=this.context.cacheDir+'/character-'+util.generateRandomUUID()+'.png';
    const file=await fs.open(path,fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
    try{
      try{
        let offset=0;
        while(offset<png.length){
          const written=await fs.write(file.fd,png.buffer.slice(png.byteOffset+offset,png.byteOffset+Math.min(png.length,offset+128*1024)));
          if(!Number.isSafeInteger(written)||written<=0||written>Math.min(128*1024,png.length-offset))throw Error('CARD_INVALID_PNG');
          offset+=written;
        }
        await fs.fsync(file.fd);
      }finally{await fs.close(file);}
      const keys=await shelf.receive('role_'+id,[{uri:fileUri.getUriFromPath(path),image:true}]);
      if(keys.length!==1||!keys[0]){
        for(const key of keys)await this.discard(id,key);
        throw Error('CARD_INVALID_PNG');
      }
      return keys[0];
    }finally{try{await fs.unlink(path);}catch(_){}}
  }
  async discard(id:string,key:string):Promise<void>{await this.shelf?.remove('role_'+id,key);}
}
