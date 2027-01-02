// Ported from GeneratedImageStore.saveToSystemGallery @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { image } from '@kit.ImageKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { photoDestinationsValid,privatePhotoPath } from '../../../core/pang/chat/chatImage';

interface PhotoFile {path:string;size:number;}

async function stagedPhoto(context:common.UIAbilityContext,source:string,temporary:string):Promise<PhotoFile>{
  if(source.startsWith('file://')){
    const path=new fileUri.FileUri(source).path;
    if(!privatePhotoPath(path,context.filesDir))throw Error('invalid photo');
    const info=await fs.lstat(path);
    if(!info.isFile()||!Number.isSafeInteger(info.size)||info.size<=0)throw Error('invalid photo');
    return {path,size:info.size};
  }
  if(!/^data:image\/(png|jpeg|webp|gif);base64,/.test(source))throw Error('invalid photo');
  const bytes=await new util.Base64Helper().decode(source.slice(source.indexOf(',')+1));
  if(!bytes.length)throw Error('invalid photo');
  const file=await fs.open(temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW);
  try{
    let at=0;
    while(at<bytes.length){
      const copied=await fs.write(file.fd,bytes.slice(at).buffer);
      if(!Number.isSafeInteger(copied)||copied<=0||copied>bytes.length-at)throw Error('incomplete photo');
      at+=copied;
    }
    await fs.fsync(file.fd);
  }finally{await fs.close(file);}
  return {path:temporary,size:bytes.length};
}

// The system chooser grants one destination. Never open a caller-provided
// destination or save automatically while loading the viewer.
export async function saveChatPhoto(context:common.UIAbilityContext,source:string):Promise<boolean>{
  const temporary=context.cacheDir+'/photo-'+util.generateRandomUUID();
  try{
    const staged=await stagedPhoto(context,source,temporary);
    const path=staged.path;
    const picture=image.createImageSource(path);
    let suffix='';
    try{
      const info=await picture.getImageInfo();
      if(!info.mimeType.startsWith('image/')||!Number.isSafeInteger(info.size.width)||
        !Number.isSafeInteger(info.size.height)||info.size.width<=0||info.size.height<=0)throw Error('bad image');
      suffix=info.mimeType==='image/jpeg'?'jpg':info.mimeType.slice(6);
      if(!/^(png|jpg|webp|heic|heif|gif|bmp)$/.test(suffix))throw Error('bad image');
    }finally{try{await picture.release();}catch(_){}}
    const library=photoAccessHelper.getPhotoAccessHelper(context);
    try{
      const sources=[fileUri.getUriFromPath(path)];
      const targets=await library.showAssetsCreationDialog(sources,
        [{title:'PANG-'+String(Date.now()),fileNameExtension:suffix,photoType:photoAccessHelper.PhotoType.IMAGE}]);
      if(!targets.length)return false;
      if(!photoDestinationsValid(targets,sources))throw Error('Unexpected photo destination');
      const from=await fs.open(path,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        if((await fs.stat(from.fd)).size!==staged.size)throw Error('incomplete photo');
        const to=await fs.open(targets[0],fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
        try{
          await fs.copyFile(from.fd,to.fd);await fs.fsync(to.fd);
          const size=(await fs.stat(from.fd)).size;
          if(size!==staged.size||size!==(await fs.stat(to.fd)).size)throw Error('incomplete photo');
        }finally{await fs.close(to);}
      }finally{await fs.close(from);}
      return true;
    }finally{
      // A cleanup failure must not turn consent cancellation or a completed copy into an error.
      try{await library.release();}catch(_){}
    }
  }finally{
    try{if(await fs.access(temporary))await fs.unlink(temporary);}catch(_){}
  }
}
