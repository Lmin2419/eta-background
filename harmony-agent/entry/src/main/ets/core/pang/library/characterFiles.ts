// CharacterCardPng.kt and CharacterRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { MAX_AVATAR_BYTES,validAvatarPng } from '../data/backupImage';
import { crc32 } from '../../backup';
import { LocalRole,PangLocalRoleRepository,LocalRoleWriteResult } from '../../role/localRoleLibrary';
import { CardEncoding,CardPreview,cardLimit,exportCard,previewCharacter,previewCharacterLink } from './characterCodec';

interface PngChunk {bytes:Uint8Array;type:string;keyword:string;content:Uint8Array}
export interface CharacterFile {card:CardPreview;original?:Uint8Array}
export interface CharacterImages {
  store(id:string,png:Uint8Array):Promise<string>;
  discard(id:string,key:string):Promise<void>;
}
function pngParts(bytes:Uint8Array,visit:(chunk:PngChunk)=>void):void{
  if(bytes.length>MAX_AVATAR_BYTES)throw Error('CARD_TOO_LARGE');
  if(!validAvatarPng(bytes))throw Error('CARD_INVALID_PNG');
  const view=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
  let index=8;
  while(index<bytes.length){
    const length=view.getUint32(index);
    const type=String.fromCharCode(bytes[index+4],bytes[index+5],bytes[index+6],bytes[index+7]);
    const data=bytes.subarray(index+8,index+8+length);
    const end=type==='tEXt'?data.indexOf(0):-1;
    let keyword='';
    if(end===4||end===5)for(let i=0;i<end;i++)keyword+=String.fromCharCode(data[i]);
    visit({bytes:bytes.subarray(index,index+12+length),type,keyword:keyword.toLowerCase(),content:data.subarray(end+1)});
    if(type==='IEND')break;
    index+=length+12;
  }
}
function readPng(bytes:Uint8Array,encoding:CardEncoding):CardPreview|null{
  let v3:Uint8Array|undefined,v2:Uint8Array|undefined;
  pngParts(bytes,chunk=>{
    if(chunk.keyword==='ccv3'&&!v3)v3=chunk.content;
    if(chunk.keyword==='chara'&&!v2)v2=chunk.content;
  });
  const payload=v3||v2;
  if(!payload)return null;
  try{
    if(payload.length>Math.ceil(cardLimit/3)*4)throw Error('CARD_TOO_LARGE');
    const encoded=encoding.text(payload);
    if(!/^[a-zA-Z0-9+/]*={0,2}$/.test(encoded)||encoded.length%4===1||encoded.includes('=')&&encoded.length%4)throw Error('CARD_INVALID_PNG');
    const bytes=encoding.decode64(encoded+'='.repeat((4-encoded.length%4)%4));
    return previewCharacter(bytes,encoding,'PNG');
  }catch(error){
    if((error as Error)?.message==='CARD_TOO_LARGE')throw error;
    throw Error(v3?'CARD_V3_INVALID':'CARD_INVALID_PNG');
  }
}
export async function prepareCharacterFile(bytes:Uint8Array,encoding:CardEncoding,readQr:(data:Uint8Array)=>Promise<string|null>):Promise<CharacterFile>{
  if(bytes.length>MAX_AVATAR_BYTES)throw Error('CARD_TOO_LARGE');
  const jpeg=bytes[0]===255&&bytes[1]===216&&bytes[2]===255;
  const png=bytes[0]===137;
  if(!jpeg&&!png)return {card:previewCharacter(bytes,encoding)};
  if(png){
    const card=readPng(bytes,encoding);
    if(card)return {card,original:bytes};
  }
  const text=await readQr(bytes);
  if(text===null)throw Error(png?'CARD_METADATA_MISSING':'CARD_QR_MISSING');
  return {card:previewCharacterLink(text,encoding,true)};
}
function textChunk(keyword:string,text:string,encoding:CardEncoding):Uint8Array{
  const data=encoding.utf8(text);
  if(data.length>cardLimit)throw Error('CARD_TOO_LARGE');
  const payload=encoding.utf8(keyword+'\0'+encoding.base64(data));
  const chunk=new Uint8Array(payload.length+12);
  const view=new DataView(chunk.buffer);
  view.setUint32(0,payload.length);chunk.set([116,69,88,116],4);chunk.set(payload,8);
  view.setUint32(8+payload.length,crc32(chunk.subarray(4,8+payload.length)));
  return chunk;
}
export function exportCharacterPng(record:LocalRole,image:Uint8Array,encoding:CardEncoding):Uint8Array{
  let size=0;
  const parts:Uint8Array[]=[];
  function push(bytes:Uint8Array):void{
    size+=bytes.length;
    if(size>MAX_AVATAR_BYTES)throw Error('CARD_TOO_LARGE');
    parts.push(bytes);
  }
  push(image.subarray(0,8));
  pngParts(image,chunk=>{
    if(chunk.keyword==='chara'||chunk.keyword==='ccv3')return;
    if(chunk.type==='IEND'){
      push(textChunk('chara',exportCard(record,2),encoding));
      push(textChunk('ccv3',exportCard(record,3),encoding));
    }
    push(chunk.bytes);
  });
  const output=new Uint8Array(size);
  let offset=0;
  for(const part of parts){output.set(part,offset);offset+=part.length;}
  return output;
}
/** A name collision always creates a separate character. The original PNG
 * becomes visible only when both image staging and the role write succeed. */
export async function importCharacter(file:CharacterFile,repo:PangLocalRoleRepository,images:CharacterImages):Promise<LocalRoleWriteResult>{
  const id=repo.reserveId();
  const {name,description,cardJson,favorite}=file.card;
  const key=file.original?await images.store(id,file.original):'';
  if(file.original&&!key)throw Error('CARD_INVALID_PNG');
  try{return await repo.save({name,description,cardJson,avatarKey:key},null,id,favorite);}
  catch(error){
    if(key)await images.discard(id,key);
    throw error;
  }
}
