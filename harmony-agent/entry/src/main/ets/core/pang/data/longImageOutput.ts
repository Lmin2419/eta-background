// Output transaction for ConversationLongImage.kt and LongImagePreviewSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { boundedBitmapDimensions } from './longImageMemoryLayout';

export interface LongImageBitmap { width:number; height:number; data:Uint8ClampedArray }
export type ImageOutputResult='saved'|'shown'|'cancelled'|'stale'|'failed';
export interface ImageOutputPort {
  encode:(bitmap:LongImageBitmap)=>Promise<ArrayBuffer>;
  stage:(png:ArrayBuffer)=>Promise<string>;
  share:(uri:string)=>Promise<void>;
  choose:(uri:string)=>Promise<string>;
  write:(target:string,png:ArrayBuffer)=>Promise<void>;
  release:(uri:string,shared:boolean)=>void;
}

export function validLongPng(bytes:ArrayBuffer,width:number,height:number):boolean{
  if(!boundedBitmapDimensions(width,height)||bytes.byteLength<45||bytes.byteLength>width*height*4+65536)return false;
  const data=new DataView(bytes);
  return data.getUint32(0)===0x89504e47&&data.getUint32(4)===0x0d0a1a0a&&
    data.getUint32(8)===13&&data.getUint32(12)===0x49484452&&data.getUint32(16)===width&&
    data.getUint32(20)===height&&data.getUint32(bytes.byteLength-8)===0x49454e44;
}

/** A native share sheet can keep reading the private copy after it opens. Album
 * copies use a fresh grant from the system dialog and release staging immediately. */
export async function outputLongImage(bitmap:LongImageBitmap,share:boolean,current:()=>boolean,port:ImageOutputPort):Promise<ImageOutputResult>{
  let uri='',shared=false;
  try{
    if(!current())return 'stale';
    if(!boundedBitmapDimensions(bitmap.width,bitmap.height)||bitmap.data.length!==bitmap.width*bitmap.height*4)return 'failed';
    const bytes=await port.encode(bitmap);
    if(!current())return 'stale';
    if(!validLongPng(bytes,bitmap.width,bitmap.height))return 'failed';
    uri=await port.stage(bytes);
    if(!uri)return 'failed';
    if(!current())return 'stale';
    if(share){
      await port.share(uri);
      shared=true;
      return 'shown';
    }
    const target=await port.choose(uri);
    if(!target)return 'cancelled';
    if(!current())return 'stale';
    await port.write(target,bytes);
    return 'saved';
  }catch(_){return 'failed';}
  finally{if(uri)port.release(uri,shared);}
}
