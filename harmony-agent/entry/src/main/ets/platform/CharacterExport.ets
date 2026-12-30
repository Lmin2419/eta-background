// CharacterRepository.kt export and defaultAvatar @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { image } from '@kit.ImageKit';
import { LengthMetricsUnit } from '@kit.ArkUI';
import { saveData,saveBinary } from './DataFiles';
import { NativeCardEncoding,readCardBytes } from './CharacterFiles';
import { qrPng } from './OfflineQrImage';
import { LocalRole } from '../core/role/localRoleLibrary';
import { exportCard } from '../core/pang/library/characterCodec';
import { exportCharacterPng } from '../core/pang/library/characterFiles';
import { CardFormat,characterFileName,characterPictureSize } from '../core/pang/library/characterExport';
import { validAvatarPng } from '../core/pang/data/backupImage';

export function exportName(context:common.UIAbilityContext,name:string,format:CardFormat):string{
  // Android resolves the translated fallback only if the sanitized name is empty.
  const candidate=characterFileName(name,format,'');
  if(candidate!=='.'+format)return candidate;
  const fallback=context.resourceManager.getStringSync($r('app.string.character_export_default_basename').id);
  if(!fallback?.trim())throw Error('CARD_INVALID_NAME');
  return characterFileName(name,format,fallback);
}

async function avatarPng(uri:string):Promise<Uint8Array>{
  const bytes=await readCardBytes(uri);
  // Keep imported PNG metadata and pixels. The core replaces only card chunks.
  if(validAvatarPng(bytes))return bytes;
  const source=image.createImageSource(bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength) as ArrayBuffer);
  try{
    const info=await source.getImageInfo();
    const size=characterPictureSize(info.size.width,info.size.height);
    const map=await source.createPixelMap({desiredSize:{width:size.width,height:size.height}});
    try{return await qrPng(map);}
    finally{await map.release();}
  }finally{await source.release();}
}

async function defaultAvatar(name:string):Promise<Uint8Array>{
  const canvas=new OffscreenCanvasRenderingContext2D(512,512,new RenderingContextSettings(true),LengthMetricsUnit.PX);
  canvas.fillStyle='#424A50';canvas.fillRect(0,0,512,512);
  canvas.font='192px sans-serif';canvas.textAlign='center';canvas.textBaseline='middle';
  canvas.fillStyle='#FFFFFF';canvas.fillText(Array.from(name)[0],256,256);
  const pixels=canvas.getImageData(0,0,512,512);
  if(pixels.width!==512||pixels.height!==512||pixels.data.length!==512*512*4||
    !pixels.data.some((value:number,index:number)=>index%4===0&&value>100))throw Error('CARD_INVALID_PNG');
  const map=await image.createPixelMap(pixels.data.buffer.slice(pixels.data.byteOffset,pixels.data.byteOffset+pixels.data.byteLength) as ArrayBuffer,
    {size:{width:512,height:512},srcPixelFormat:image.PixelMapFormat.RGBA_8888,pixelFormat:image.PixelMapFormat.RGBA_8888});
  try{return await qrPng(map);}
  finally{await map.release();}
}

export async function saveCharacter(context:common.UIAbilityContext,role:LocalRole,format:CardFormat,uri:string):Promise<boolean>{
  const name=exportName(context,role.name,format);
  if(format==='json')return saveData(context,name,exportCard(role));
  if(role.avatarKey&&!uri)throw Error('CARD_INVALID_PNG');
  const picture=uri?await avatarPng(uri):await defaultAvatar(role.name);
  return saveBinary(context,name,exportCharacterPng(role,picture,new NativeCardEncoding()));
}
