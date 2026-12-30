// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/imagegen/GeneratedImageStore.kt
// and ImageGenClients.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs, fileUri, picker } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { image } from '@kit.ImageKit';
import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { ImagePort, ImageWire, validImageDownload, IMAGE_DOWNLOAD_BYTES, IMAGE_REFERENCE_BYTES, IMAGE_RESPONSE_BYTES } from '../../../core/pang/media/imageGen';

const MAX_BYTES=IMAGE_DOWNLOAD_BYTES;
// ImageGenToolExecutor.kt only applies this bound to local reference inputs.
const LOCAL_REFERENCE_BYTES=20*1024*1024;
function selectedBytes(bytes:Uint8Array):ArrayBuffer{
  if(!bytes.byteLength)throw Error('empty image');
  if(bytes.byteOffset===0&&bytes.byteLength===bytes.buffer.byteLength)return bytes.buffer as ArrayBuffer;
  return bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength) as ArrayBuffer;
}
function validSize(size:image.Size):boolean{
  return Number.isSafeInteger(size.width)&&size.width>0&&Number.isSafeInteger(size.height)&&size.height>0&&
    Number.isSafeInteger(size.width*size.height*4);
}

export class ImageStudioPort implements ImagePort {
  private context:common.UIAbilityContext;
  private active?:http.HttpRequest;
  private root:string;
  constructor(context:common.UIAbilityContext){this.context=context;this.root=context.filesDir+'/generated-images';}
  private path(id:string):string{
    if(!/^[A-Za-z0-9_-]{1,80}$/.test(id))throw Error('invalid image');
    return this.root+'/'+id+'.png';
  }
  uri(id:string):string{return fileUri.getUriFromPath(this.path(id));}
  async size(id:string):Promise<number>{return (await fs.stat(this.path(id))).size;}
  private detach(req:http.HttpRequest):void{
    // Invalidate before calling the system, even when destroy() throws.
    // A later reply must not be accepted or detach the next generation.
    if(this.active!==req)return;
    this.active=undefined;
    try{req.destroy();}catch(_){}
  }
  cancel():void{if(this.active)this.detach(this.active);}
  private async edit(wire:ImageWire):Promise<http.MultiFormData[]>{
    const parts:http.MultiFormData[]=[];
    for(const key of Object.keys(wire.body)){
      parts.push({name:key,contentType:'text/plain',data:String(wire.body[key])});
    }
    const refs=wire.edits||[wire.edit||''];
    for(let i=0;i<refs.length;i++){
      const ref=refs[i],mime=ref.slice(5,ref.indexOf(';'));
      const bytes=await new util.Base64Helper().decode(ref.split(',')[1]);
      parts.push({name:refs.length>1?'image[]':'image',contentType:mime,
        remoteFileName:'ref_'+String(i)+'.'+mime.split('/')[1],data:selectedBytes(bytes)});
    }
    return parts;
  }
  async request(wire:ImageWire):Promise<string>{
    if(deviceInfo.sdkApiVersion<23)throw Error('requires API 23');
    const req=http.createHttp();this.active=req;
    try{
      const options:http.HttpRequestOptions={method:http.RequestMethod.POST,header:wire.headers,
        usingCache:false,maxRedirects:0,maxLimit:IMAGE_RESPONSE_BYTES,connectTimeout:15000,readTimeout:120000,expectDataType:http.HttpDataType.STRING};
      if(wire.edit){
        wire.headers['Content-Type']='multipart/form-data';options.multiFormDataList=await this.edit(wire);
      }else options.extraData=JSON.stringify(wire.body);
      // Preparing multipart data yields to the UI and can race a stop action.
      if(this.active!==req)throw Error('image request cancelled');
      const response=await req.request(wire.url,options);
      if(this.active!==req)throw Error('image request cancelled');
      if(response.responseCode!==200)throw Error('image request failed');
      return response.result as string;
    }catch(_){throw Error('image request failed');}
    finally{this.detach(req);}
  }
  async download(url:string):Promise<string>{
    if(deviceInfo.sdkApiVersion<23||!validImageDownload(url))throw Error('invalid url');
    const req=http.createHttp();this.active=req;
    try{
      const response=await req.request(url,{method:http.RequestMethod.GET,header:{Accept:'image/*'},
        usingCache:false,maxRedirects:0,maxLimit:MAX_BYTES,connectTimeout:15000,readTimeout:60000,
        expectDataType:http.HttpDataType.ARRAY_BUFFER});
      if(this.active!==req||response.responseCode!==200)throw Error('download failed');
      return await new util.Base64Helper().encodeToString(new Uint8Array(response.result as ArrayBuffer));
    }catch(_){throw Error('download failed');}
    finally{this.detach(req);}
  }
  private async write(path:string,bytes:ArrayBuffer):Promise<void>{
    if(!bytes.byteLength)throw Error('image write failed');
    try{
      const mode=fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC;
      const file=await fs.open(path,path.startsWith('file://')?mode:mode|fs.OpenMode.NOFOLLOW);
      try{
        let offset=0;
        while(offset<bytes.byteLength){
          const count=await fs.write(file.fd,bytes.slice(offset));
          if(!Number.isSafeInteger(count)||count<=0||count>bytes.byteLength-offset)throw Error('image write failed');
          offset+=count;
        }
        await fs.fsync(file.fd);
        if((await fs.stat(file.fd)).size!==bytes.byteLength)throw Error('image write failed');
      }finally{await fs.close(file);}
    }catch(_){throw Error('image write failed');}
  }
  private async read(id:string,reference:boolean=false):Promise<ArrayBuffer>{
    try{
      const file=await fs.open(this.path(id),fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        const stat=await fs.stat(file.fd);
        if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<=0||(reference&&stat.size>LOCAL_REFERENCE_BYTES))throw Error('invalid file');
        const bytes=new Uint8Array(stat.size);
        const chunk=new ArrayBuffer(Math.min(stat.size,256*1024));
        let offset=0;
        while(offset<stat.size){
          const n=await fs.read(file.fd,chunk);
          if(!Number.isSafeInteger(n)||n<=0||n>stat.size-offset||n>chunk.byteLength)throw Error('image read failed');
          bytes.set(new Uint8Array(chunk,0,n),offset);
          offset+=n;
        }
        // Never export a prefix if the file changed between stat and the last read.
        if(await fs.read(file.fd,chunk)!==0)throw Error('image changed');
        return bytes.buffer as ArrayBuffer;
      }finally{await fs.close(file);}
    }catch(_){throw Error('image read failed');}
  }
  // packToData defaults to 25 MB. Use ImageKit's file encoder for large
  // images so neither a panoramic dimension nor that buffer cuts them off.
  private async encodeFile(id:string,source:image.ImageSource):Promise<void>{
    if(!await fs.access(this.root))await fs.mkdir(this.root,true);
    const file=await fs.open(this.path(id),fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
    try{
      const packer=image.createImagePacker();
      try{await packer.packToFile(source,file.fd,{format:'image/png',quality:100});}
      finally{try{await packer.release();}catch(_){}}
      await fs.fsync(file.fd);
      const size=(await fs.stat(file.fd)).size;
      if(!Number.isSafeInteger(size)||size<=0)throw Error('image write failed');
    }finally{await fs.close(file);}
  }
  async save(id:string,data:string):Promise<image.Size>{
    if(data.length>Math.ceil(MAX_BYTES/3)*4)throw Error('image too large');
    const bytes=await new util.Base64Helper().decode(data);
    if(!bytes.length)throw Error('image save failed');
    if(bytes.length>MAX_BYTES)throw Error('image too large');
    const source=image.createImageSource(selectedBytes(bytes));
    try{
      const info=await source.getImageInfo(),size=info.size;
      if(!['image/png','image/jpeg','image/webp'].includes(info.mimeType)||!validSize(size))throw Error('invalid image');
      if(size.width*size.height*4>=24*1024*1024){
        await this.encodeFile(id,source);
        return size;
      }
      const pixels=await source.createPixelMap();
      try{
        const packer=image.createImagePacker();
        try{
          const png=await packer.packToData(pixels,{format:'image/png',quality:100});
          if(!png.byteLength)throw Error('empty image');
          if(!await fs.access(this.root))await fs.mkdir(this.root,true);
          await this.write(this.path(id),png);
        }finally{try{await packer.release();}catch(_){}}
      }finally{try{await pixels.release();}catch(_){}}
      return size;
    }catch(_){throw Error('image save failed');}
    finally{try{await source.release();}catch(_){}}
  }
  async prepareReference(url:string,dimensions?:(width:number,height:number)=>void):Promise<string>{
    const helper=new util.Base64Helper();
    const bytes=await helper.decode(url.slice(url.indexOf(',')+1));
    if(!bytes.length)throw Error('image reference failed');
    const source=image.createImageSource(selectedBytes(bytes));
    try{
      const info=await source.getImageInfo(),size=info.size;
      if(!['image/png','image/jpeg','image/webp'].includes(info.mimeType)||!validSize(size))throw Error('invalid reference');
      if(Math.max(size.width,size.height)<=2048&&bytes.length<=IMAGE_REFERENCE_BYTES){
        dimensions?.(size.width,size.height);
        return 'data:'+info.mimeType+';base64,'+url.slice(url.indexOf(',')+1);
      }
      // Mirror BitmapFactory.inSampleSize and query the decoded dimensions:
      // the native decoder may round the two axes independently.
      let sample=1;
      while(Math.floor(Math.max(size.width,size.height)/sample)>2048)sample*=2;
      const pixels=await source.createPixelMap({desiredSize:{
        width:Math.max(1,Math.floor(size.width/sample)),height:Math.max(1,Math.floor(size.height/sample))
      }});
      try{
        const decoded=await pixels.getImageInfo();
        if(!validSize(decoded.size))throw Error('invalid reference');
        const hasAlpha=info.mimeType==='image/png'&&
          (decoded.alphaType===image.AlphaType.PREMUL||decoded.alphaType===image.AlphaType.UNPREMUL);
        const formats:string[]=hasAlpha?['image/png','image/jpeg']:['image/jpeg'];
        for(const mime of formats){
          const packer=image.createImagePacker();
          try{
            const result=await packer.packToData(pixels,{format:mime,quality:mime==='image/png'?100:90});
            // ImageGenClients.kt uses 4 MiB to decide whether a PNG needs
            // JPEG fallback. It does not reject the final quality-90 JPEG.
            if(!result.byteLength||mime==='image/png'&&result.byteLength>IMAGE_REFERENCE_BYTES)continue;
            const body=await helper.encodeToString(new Uint8Array(result));
            if(!body)throw Error('empty reference');
            dimensions?.(decoded.size.width,decoded.size.height);
            return 'data:'+mime+';base64,'+body;
          }finally{try{await packer.release();}catch(_){}}
        }
        throw Error('reference too large');
      }finally{try{await pixels.release();}catch(_){}}
    }catch(_){throw Error('image reference failed');}
    finally{try{await source.release();}catch(_){}}
  }
  async reference(id:string):Promise<string>{
    return 'data:image/png;base64,'+await new util.Base64Helper().encodeToString(new Uint8Array(await this.read(id,true)));
  }
  async missing(id:string):Promise<boolean>{
    try{await fs.stat(this.path(id));return false;}
    catch(error){
      if((error as BusinessError)?.code===13900002)return true;
      throw Error('image lookup failed');
    }
  }
  async remove(id:string):Promise<void>{
    try{await fs.unlink(this.path(id));}
    catch(error){
      if((error as BusinessError)?.code===13900002)return;
      throw Error('image removal failed');
    }
  }
  async export(id:string):Promise<boolean>{
    const uris=await new picker.DocumentViewPicker(this.context).save({newFileNames:['PANG-'+id+'.png'],fileSuffixChoices:['PNG|.png']});
    if(!uris?.length)return false;
    if(uris.length!==1||!/^file:\/\/\S+$/.test(uris[0]))throw Error('invalid uri');
    await this.write(uris[0],await this.read(id));return true;
  }
}
