// Ported from CharacterRepository.kt and CharacterQr.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { image } from '@kit.ImageKit';
import { qrSampleSize,readQrLuma } from '../core/eta/offlineQrReader';

export async function readQrImage(data:Uint8Array):Promise<string|null>{
  const source=image.createImageSource(data.buffer.slice(data.byteOffset,data.byteOffset+data.byteLength) as ArrayBuffer);
  try{
    const info=await source.getImageInfo(),sample=qrSampleSize(info.size.width,info.size.height);
    if(!sample)return null;
    const width=Math.floor(info.size.width/sample),height=Math.floor(info.size.height/sample);
    if(width<21||height<21)return null;
    const map=await source.createPixelMap({desiredSize:{width,height},desiredPixelFormat:image.PixelMapFormat.RGBA_8888});
    try{
      const actual=await map.getImageInfo();
      if(actual.size.width!==width||actual.size.height!==height||actual.pixelFormat!==image.PixelMapFormat.RGBA_8888)return null;
      const bytes=new ArrayBuffer(width*height*4);
      await map.readPixelsToBuffer(bytes);
      const rgba=new Uint8Array(bytes),gray=new Uint8Array(width*height);
      for(let i=0;i<gray.length;i++){
        const p=4*i;
        gray[i]=(rgba[p]+2*rgba[p+1]+rgba[p+2])>>2;
      }
      return readQrLuma(gray,width,height);
    }finally{await map.release();}
  }catch(_){return null;}
  finally{await source.release();}
}
