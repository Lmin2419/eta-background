// Ported from ui/components/{ChatImageCache,ChatMessageItem}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { image } from '@kit.ImageKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { ChatImageCache,DecodedImage,imageSamplingFactor } from '../../../core/pang/media/chatImageCache';

export const chatImagePixels=new ChatImageCache<image.PixelMap>();

export async function releaseChatPixels(pixels:image.PixelMap):Promise<void>{
  try{await pixels.release();}catch(_){}
}

async function sample(source:image.ImageSource,limit:number,active:()=>boolean):Promise<DecodedImage<image.PixelMap>>{
  let pixels:image.PixelMap|undefined;
  try{
    const size=(await source.getImageInfo()).size;
    const by=imageSamplingFactor(size.width,size.height,limit);
    if(!active())throw Error('CANCELLED');
    pixels=await source.createPixelMap({editable:false,desiredSize:{
      width:Math.max(1,Math.floor(size.width/by)),height:Math.max(1,Math.floor(size.height/by))
    }});
    const bytes=pixels.getPixelBytesNumber();
    if(!Number.isSafeInteger(bytes)||bytes<=0)throw Error('EMPTY_IMAGE');
    return {pixels,bytes};
  }catch(_){
    if(pixels)await releaseChatPixels(pixels);
    throw Error('IMAGE_DECODE_FAILED');
  }finally{try{await source.release();}catch(_){}}
}

// The only accepted sources are existing app-local selections or inline images.
// Never hand a network address to the decoder.
export async function decodeChatImage(uri:string,limit:number,active:()=>boolean):Promise<DecodedImage<image.PixelMap>>{
  if(uri.startsWith('file://')){
    const file=await fs.open(uri,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      if(!active())throw Error('CANCELLED');
      return await sample(image.createImageSource(file.fd),limit,active);
    }finally{try{await fs.close(file);}catch(_){}}
  }
  if(!/^data:image\/[\w.+-]+;base64,/i.test(uri))throw Error('INVALID_IMAGE');
  const data=await new util.Base64Helper().decode(uri.slice(uri.indexOf(',')+1));
  if(!data.byteLength||!active())throw Error('EMPTY_IMAGE');
  const bytes=data.byteOffset===0&&data.byteLength===data.buffer.byteLength?data.buffer:data.slice().buffer;
  return sample(image.createImageSource(bytes),limit,active);
}
