// Android LongImagePreviewSheet and ConversationLongImage @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { showPngShare,showTextShare } from '../../../default/ets/platform/ShareService';
import { ImageOutputPort,LongImageBitmap } from '../core/pang/data/longImageOutput';
import { AlbumPort,GallerySource } from '../core/pang/data/gallerySave49';

// Present a system chooser. Only the person using it chooses a destination.
export function shareSelectionText(context:common.UIAbilityContext,text:string):Promise<void>{
  return showTextShare(context,text);
}

const SHARE_EXPIRY=30*60*1000;
async function encodePng(bitmap:LongImageBitmap):Promise<ArrayBuffer>{
  const map=await image.createPixelMap(bitmap.data.buffer.slice(bitmap.data.byteOffset,bitmap.data.byteOffset+bitmap.data.byteLength),
    {size:{width:bitmap.width,height:bitmap.height},srcPixelFormat:image.PixelMapFormat.RGBA_8888,pixelFormat:image.PixelMapFormat.RGBA_8888});
  try{
    const packer=image.createImagePacker();
    try{return await packer.packToData(map,{format:'image/png',quality:100});}
    finally{await packer.release();}
  }finally{await map.release();}
}

async function writePng(path:string,bytes:ArrayBuffer,create:boolean):Promise<void>{
  if(!bytes.byteLength||!path.trim())throw Error('Missing PNG destination or bytes');
  const file=await fs.open(path,create?fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC:fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
  try{
    let at=0;
    while(at<bytes.byteLength){
      const written=await fs.write(file.fd,bytes.slice(at));
      if(!Number.isSafeInteger(written)||written<=0||written>bytes.byteLength-at)throw Error('PNG write failed');
      at+=written;
    }
    await fs.fsync(file.fd);
    if((await fs.stat(file.fd)).size!==bytes.byteLength)throw Error('Incomplete PNG');
  }finally{await fs.close(file);}
}

function remove(path:string):void{try{fs.unlinkSync(path);}catch(_){}}
function prune(root:string):void{
  try{
    for(const name of fs.listFileSync(root)){
      const match=/^([0-9]{13})-[a-f0-9-]{36}\.png$/.exec(name);
      if(match&&Number(match[1])+SHARE_EXPIRY<Date.now())remove(root+'/'+name);
    }
  }catch(_){}
}

export function imageOutputPort(context:common.UIAbilityContext):ImageOutputPort{
  const root=context.cacheDir+'/long-images';
  const path=root+'/'+String(Date.now())+'-'+util.generateRandomUUID()+'.png';
  return {
    encode:encodePng,
    stage:async(bytes:ArrayBuffer):Promise<string>=>{
      if(!fs.accessSync(root))fs.mkdirSync(root,true);
      prune(root);
      try{
        await writePng(path,bytes,true);
        const uri=fileUri.getUriFromPath(path);
        // No URI means the caller cannot release the staged file.
        if(!uri.trim())throw Error('Unavailable PNG URI');
        return uri;
      }catch(e){remove(path);throw e as Error;}
    },
    share:(uri:string):Promise<void>=>showPngShare(context,uri),
    choose:async(uri:string):Promise<string>=>{
      const library=photoAccessHelper.getPhotoAccessHelper(context);
      try{
        const targets=await library.showAssetsCreationDialog([uri],[{title:'PANG-'+String(Date.now()),
          fileNameExtension:'png',photoType:photoAccessHelper.PhotoType.IMAGE}]);
        return targets.length===1?targets[0]:'';
      }finally{await library.release();}
    },
    write:(target:string,bytes:ArrayBuffer):Promise<void>=>writePng(target,bytes,false),
    release:(_uri:string,shared:boolean):void=>{
      if(shared)setTimeout(()=>remove(path),SHARE_EXPIRY);
      else remove(path);
    }
  };
}

// PhotoAccessHelper only returns write grants for newly created album entries.
// Rollback uses the system's confirmation dialog for those returned URIs only.
export function articleAlbum(context:common.UIAbilityContext):AlbumPort{
  return {
    encode:encodePng,
    stage:async(bytes:ArrayBuffer):Promise<GallerySource>=>{
      const staged=imageOutputPort(context);
      const uri=await staged.stage(bytes);
      return {uri:uri,release:()=>{staged.release(uri,false);}};
    },
    create:async(uris:string[],offset:number):Promise<string[]>=>{
      const library=photoAccessHelper.getPhotoAccessHelper(context);
      try{
        const stamp=Date.now().toString();
        const entries:photoAccessHelper.PhotoCreationConfig[]=uris.map((_:string,index:number):photoAccessHelper.PhotoCreationConfig=>{
          return {title:'PANG-'+stamp+'-'+String(offset+index+1),fileNameExtension:'png',photoType:photoAccessHelper.PhotoType.IMAGE};
        });
        return await library.showAssetsCreationDialog(uris,entries);
      }finally{await library.release().catch(()=>{});}
    },
    copy:async(source:string,target:string):Promise<void>=>{
      const from=await fs.open(source,fs.OpenMode.READ_ONLY);
      try{
        const length=(await fs.stat(from.fd)).size;
        if(!Number.isSafeInteger(length)||length<=0||!target.trim()||target===source)throw Error('Invalid image copy');
        const to=await fs.open(target,fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
        try{
          await fs.copyFile(from.fd,to.fd);
          await fs.fsync(to.fd);
          if((await fs.stat(to.fd)).size!==length)throw Error('incomplete image');
        }finally{await fs.close(to);}
      }finally{await fs.close(from);}
    },
    rollback:async(targets:string[]):Promise<void>=>{
      await photoAccessHelper.MediaAssetChangeRequest.deleteAssets(context,targets);
    }
  };
}
