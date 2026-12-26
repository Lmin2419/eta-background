// Public ImageKit only, no file/URI/URL overload and no native permission added.
import { image } from '@kit.ImageKit';
import { PngPreviewDecoder, PngSize, PreviewDecodedImage } from '../../../core/pang/media/selectedPngPreview';
export class SelectedPngDecoder implements PngPreviewDecoder<image.PixelMap> {
  async decode(buffer:ArrayBuffer,size:PngSize):Promise<PreviewDecodedImage<image.PixelMap>>{
    const source=image.createImageSource(buffer);
    if(!source)throw Error('image decode unavailable');
    let pixel:image.PixelMap|undefined;
    try{
      const info=await source.getImageInfo(0);
      if(info.size.width!==size.width||info.size.height!==size.height)throw Error('image size mismatch');
      pixel=await source.createPixelMap({editable:false});
      const actual=await pixel.getImageInfo();
      if(actual.size.width!==size.width||actual.size.height!==size.height)throw Error('image size mismatch');
      const held=pixel;
      return {value:held,size:{width:actual.size.width,height:actual.size.height},release:()=>held.release()};
    }catch(_){if(pixel)try{await pixel.release();}catch(_){}throw new Error('Selected image decode failed');}
    finally{try{await source.release();}catch(_){}}
  }
}
