// Ported from GeneratedImageStore.saveToSystemGallery @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { image } from '@kit.ImageKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { privatePhotoPath } from '../../../core/pang/chat/chatImage';

async function stagedPhoto(context:common.UIAbilityContext,source:string,temporary:string):Promise<string>{
  if(source.startsWith('file://')){
    const path=new fileUri.FileUri(source).path;
    if(!privatePhotoPath(path,context.filesDir)||!(await fs.lstat(path)).isFile())throw Error('invalid photo');
    return path;
  }
  if(!/^data:image\/(png|jpeg|webp|gif);base64,/.test(source))throw Error('invalid photo');
  const bytes=new util.Base64Helper().decodeSync(source.slice(source.indexOf(',')+1));
  const file=await fs.open(temporary,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW);
  try{
    let at=0;
    while(at<bytes.length){
      const copied=await fs.write(file.fd,bytes.slice(at).buffer);
      if(copied<=0)throw Error('incomplete photo');
      at+=copied;
    }
    await fs.fsync(file.fd);
  }finally{await fs.close(file);}
  return temporary;
}

// The system chooser grants one destination. Never open a caller-provided
// destination or save automatically while loading the viewer.
export async function saveChatPhoto(context:common.UIAbilityContext,source:string):Promise<boolean>{
  const temporary=context.cacheDir+'/photo-'+util.generateRandomUUID();
  try{
    const path=await stagedPhoto(context,source,temporary);
    const picture=image.createImageSource(path);
    let suffix='';
    try{
      const info=await picture.getImageInfo();
      if(!info.mimeType.startsWith('image/'))throw Error('bad image');
      suffix=info.mimeType==='image/jpeg'?'jpg':info.mimeType.slice(6);
      if(!/^(png|jpg|webp|heic|heif|gif|bmp)$/.test(suffix))throw Error('bad image');
    }finally{await picture.release();}
    const library=photoAccessHelper.getPhotoAccessHelper(context);
    try{
      const targets=await library.showAssetsCreationDialog([fileUri.getUriFromPath(path)],
        [{title:'PANG-'+String(Date.now()),fileNameExtension:suffix,photoType:photoAccessHelper.PhotoType.IMAGE}]);
      if(targets.length!==1)return false;
      const from=await fs.open(path,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        const to=await fs.open(targets[0],fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
        try{
          await fs.copyFile(from.fd,to.fd);await fs.fsync(to.fd);
          if((await fs.stat(from.fd)).size!==(await fs.stat(to.fd)).size)throw Error('incomplete photo');
        }finally{await fs.close(to);}
      }finally{await fs.close(from);}
      return true;
    }finally{await library.release();}
  }finally{
    try{if(await fs.access(temporary))await fs.unlink(temporary);}catch(_){}
  }
}
