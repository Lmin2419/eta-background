// Android LongImagePreviewSheet and ConversationLongImage @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { utf8Bytes } from './Utf8';
import { writeMarkdownBytes } from '../core/eta/markdownExportWriter';
import { canShareMarkdownName, expiredShareFolder } from '../core/pang/chat/conversationShare';
import { showPngShare,showTextShare,showMarkdownShare } from '../../../default/ets/platform/ShareService';
import { ImageOutputPort,LongImageBitmap } from '../core/pang/data/longImageOutput';
import { AlbumPort,GallerySource } from '../core/pang/data/gallerySave49';

// Present a system chooser. Only the person using it chooses a destination.
export async function shareSelectionText(context:common.UIAbilityContext,text:string):Promise<void>{
  if(!text)throw Error('No text to share');
  await showTextShare(context,text);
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

async function remove(path:string):Promise<void>{try{await fs.unlink(path);}catch(_){}}
async function prune(root:string):Promise<void>{
  try{
    for(const name of await fs.listFile(root)){
      const match=/^([0-9]{13})-[a-f0-9-]{36}\.png$/.exec(name);
      if(match&&Number(match[1])+SHARE_EXPIRY<Date.now())await remove(root+'/'+name);
    }
  }catch(_){}
}

// Once the system has created album entries the caller needs their exact
// URIs, even when closing the picker fails. Otherwise a failed copy cannot
// be rolled back. Preserve a rejection from the dialog for the same reason.
async function closePhotoPicker(library:photoAccessHelper.PhotoAccessHelper):Promise<void>{
  try{await library.release();}catch(_){/* Disconnected helpers have nothing left to close. */}
}

export function imageOutputPort(context:common.UIAbilityContext):ImageOutputPort{
  const root=context.cacheDir+'/long-images';
  const path=root+'/'+String(Date.now())+'-'+util.generateRandomUUID()+'.png';
  return {
    encode:encodePng,
    stage:async(bytes:ArrayBuffer):Promise<string>=>{
      if(!await fs.access(root))await fs.mkdir(root,true);
      await prune(root);
      try{
        await writePng(path,bytes,true);
        const uri=fileUri.getUriFromPath(path);
        // No URI means the caller cannot release the staged file.
        if(!uri.trim())throw Error('Unavailable PNG URI');
        return uri;
      }catch(e){await remove(path);throw e as Error;}
    },
    share:(uri:string):Promise<void>=>showPngShare(context,uri),
    choose:async(uri:string):Promise<string>=>{
      const library=photoAccessHelper.getPhotoAccessHelper(context);
      try{
        const targets=await library.showAssetsCreationDialog([uri],[{title:'PANG-'+String(Date.now()),
          fileNameExtension:'png',photoType:photoAccessHelper.PhotoType.IMAGE}]);
        return targets.length===1?targets[0]:'';
      }finally{await closePhotoPicker(library);}
    },
    write:(target:string,bytes:ArrayBuffer):Promise<void>=>writePng(target,bytes,false),
    release:(_uri:string,shared:boolean):void=>{
      if(shared)setTimeout(()=>remove(path),SHARE_EXPIRY);
      else void remove(path);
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
      }finally{await closePhotoPicker(library);}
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

// ConversationShare.kt. Give only the selected recipient a single file, never a directory.
async function clearSharedConversation(folder:string):Promise<void>{
  try{
    for(const name of await fs.listFile(folder)){
      if(canShareMarkdownName(name)&&(await fs.lstat(folder+'/'+name)).isFile())await fs.unlink(folder+'/'+name);
    }
    await fs.rmdir(folder);
  }catch(_){}
}

export async function shareConversationDocument(context:common.UIAbilityContext,name:string,markdown:string):Promise<void>{
  if(!canShareMarkdownName(name)||!markdown||!context.cacheDir)throw Error('Invalid Markdown snapshot');
  const root=context.cacheDir+'/shared_conversations';
  if(!await fs.access(root))await fs.mkdir(root,true);
  const now=Date.now();
  for(const entry of await fs.listFile(root)){
    const folder=root+'/'+entry;
    if(!expiredShareFolder(entry,now))continue;
    // An older share can disappear while this directory is being enumerated.
    try{if((await fs.lstat(folder)).isDirectory())await clearSharedConversation(folder);}catch(_){}
  }
  const folder=root+'/'+String(now)+'-'+util.generateRandomUUID(), path=folder+'/'+name;
  await fs.mkdir(folder);
  try{
    const bytes=utf8Bytes(markdown);
    if(!bytes?.byteLength)throw Error('Empty document');
    const file=await fs.open(path,fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.NOFOLLOW);
    try{
      await writeMarkdownBytes(bytes,(chunk:Uint8Array):Promise<number>=>fs.write(file.fd,chunk.buffer),'Write failed');
      await fs.fsync(file.fd);
      if((await fs.stat(file.fd)).size!==bytes.byteLength)throw Error('Incomplete document');
    }finally{await fs.close(file);}
    const uri=fileUri.getUriFromPath(path);
    if(!uri)throw Error('No file URI');
    await showMarkdownShare(context,uri);
  }catch(_){
    await clearSharedConversation(folder);
    throw Error('Document share unavailable');
  }
}
