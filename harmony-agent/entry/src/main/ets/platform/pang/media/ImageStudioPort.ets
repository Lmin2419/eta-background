import { common } from '@kit.AbilityKit';
import { fileIo as fs, fileUri, picker } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { image } from '@kit.ImageKit';
import { http } from '@kit.NetworkKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { ImagePort, ImageWire, validImageDownload, IMAGE_DOWNLOAD_BYTES, IMAGE_REFERENCE_BYTES, IMAGE_RESPONSE_BYTES } from '../../../core/pang/media/imageGen';

const MAX_BYTES=IMAGE_DOWNLOAD_BYTES;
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
  cancel():void{this.active?.destroy();this.active=undefined;}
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
        remoteFileName:'ref_'+String(i)+'.'+mime.split('/')[1],data:bytes.buffer as ArrayBuffer});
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
    finally{if(this.active===req){req.destroy();this.active=undefined;}}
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
    finally{if(this.active===req){req.destroy();this.active=undefined;}}
  }
  private async write(path:string,bytes:ArrayBuffer):Promise<void>{
    try{
      const mode=fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC;
      const file=await fs.open(path,path.startsWith('file://')?mode:mode|fs.OpenMode.NOFOLLOW);
      try{
        let offset=0;
        while(offset<bytes.byteLength){
          const count=await fs.write(file.fd,bytes.slice(offset));
          if(count<=0||count>bytes.byteLength-offset)throw Error('image write failed');
          offset+=count;
        }
        await fs.fsync(file.fd);
      }finally{await fs.close(file);}
    }catch(_){throw Error('image write failed');}
  }
  private async read(id:string):Promise<ArrayBuffer>{
    try{
      const file=await fs.open(this.path(id),fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        const stat=await fs.stat(file.fd);
        if(!stat.isFile()||stat.size<=0||stat.size>MAX_BYTES*2)throw Error('invalid file');
        const bytes=new Uint8Array(stat.size);
        const chunk=new ArrayBuffer(Math.min(stat.size,256*1024));
        let offset=0;
        while(offset<stat.size){
          const n=await fs.read(file.fd,chunk);
          if(n<=0||n>stat.size-offset)throw Error('image read failed');
          bytes.set(new Uint8Array(chunk,0,n),offset);
          offset+=n;
        }
        // Never export a prefix if the file changed between stat and the last read.
        if(await fs.read(file.fd,chunk)!==0)throw Error('image changed');
        return bytes.buffer as ArrayBuffer;
      }finally{await fs.close(file);}
    }catch(_){throw Error('image read failed');}
  }
  async save(id:string,data:string):Promise<image.Size>{
    if(data.length>Math.ceil(MAX_BYTES/3)*4)throw Error('image too large');
    const bytes=await new util.Base64Helper().decode(data);
    if(bytes.length>MAX_BYTES)throw Error('image too large');
    const source=image.createImageSource(bytes.buffer as ArrayBuffer);
    try{
      const info=await source.getImageInfo(),size=info.size;
      if(!['image/png','image/jpeg','image/webp'].includes(info.mimeType)||size.width<1||size.height<1||
        size.width>8192||size.height>8192||size.width*size.height>18000000)throw Error('invalid image');
      const pixels=await source.createPixelMap();
      try{
        const packer=image.createImagePacker();
        try{
          const png=await packer.packToData(pixels,{format:'image/png',quality:100});
          if(png.byteLength>MAX_BYTES*2)throw Error('image too large');
          if(!await fs.access(this.root))await fs.mkdir(this.root,true);
          await this.write(this.path(id),png);
        }finally{await packer.release();}
      }finally{await pixels.release();}
      return size;
    }catch(_){throw Error('image save failed');}
    finally{await source.release();}
  }
  async prepareReference(url:string):Promise<string>{
    const helper=new util.Base64Helper();
    const bytes=await helper.decode(url.slice(url.indexOf(',')+1));
    const source=image.createImageSource(bytes.buffer as ArrayBuffer);
    try{
      const info=await source.getImageInfo(),size=info.size;
      if(!['image/png','image/jpeg','image/webp'].includes(info.mimeType)||size.width<1||size.height<1)throw Error('invalid reference');
      const ratio=Math.min(1,2048/Math.max(size.width,size.height));
      if(ratio===1&&bytes.length<=IMAGE_REFERENCE_BYTES)return url;
      const pixels=await source.createPixelMap({desiredSize:{
        width:Math.max(1,Math.floor(size.width*ratio)),height:Math.max(1,Math.floor(size.height*ratio))
      }});
      try{
        for(const mime of ['image/png','image/jpeg']){
          const packer=image.createImagePacker();
          try{
            const result=await packer.packToData(pixels,{format:mime,quality:mime==='image/png'?100:90});
            if(result.byteLength<=IMAGE_REFERENCE_BYTES)return 'data:'+mime+';base64,'+await helper.encodeToString(new Uint8Array(result));
          }finally{await packer.release();}
        }
        throw Error('reference too large');
      }finally{await pixels.release();}
    }catch(_){throw Error('image reference failed');}
    finally{await source.release();}
  }
  async reference(id:string):Promise<string>{
    return 'data:image/png;base64,'+await new util.Base64Helper().encodeToString(new Uint8Array(await this.read(id)));
  }
  async remove(id:string):Promise<void>{
    try{await fs.unlink(this.path(id));}
    catch(_){throw Error('image removal failed');}
  }
  async export(id:string):Promise<boolean>{
    const uris=await new picker.DocumentViewPicker(this.context).save({newFileNames:['PANG-'+id+'.png'],fileSuffixChoices:['PNG|.png']});
    if(!uris?.length)return false;
    if(!uris[0].startsWith('file://'))throw Error('invalid uri');
    await this.write(uris[0],await this.read(id));return true;
  }
}
