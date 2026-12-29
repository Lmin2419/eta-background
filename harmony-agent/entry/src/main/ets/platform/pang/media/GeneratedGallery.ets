// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/GeneratedImageMessageCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { imageOutputPort } from '../../ShareDevice';
import { privatePhotoPath } from '../../../core/pang/chat/chatImage';

async function generatedFile(context:common.UIAbilityContext,uri:string):Promise<string>{
  if(!uri.startsWith('file://'))throw Error('Expected local image');
  const path=new fileUri.FileUri(uri).path;
  if(!privatePhotoPath(path,context.filesDir)||!path.startsWith(context.filesDir+'/generated-images/'))throw Error('Missing generated image');
  const info=await fs.lstat(path);
  if(!info.isFile()||!Number.isSafeInteger(info.size)||info.size<=0)throw Error('Missing generated image');
  return path;
}
export async function shareGenerated(context:common.UIAbilityContext,uri:string):Promise<void>{
  const path=await generatedFile(context,uri);
  await imageOutputPort(context).share(fileUri.getUriFromPath(path));
}

async function copyAsset(path:string,target:string):Promise<void>{
  const from=await fs.open(path,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
  try{
    const to=await fs.open(target,fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
    try{
      await fs.copyFile(from.fd,to.fd);await fs.fsync(to.fd);
      const size=(await fs.stat(from.fd)).size;
      if(!Number.isSafeInteger(size)||size<=0||size!==(await fs.stat(to.fd)).size)throw Error('Incomplete photo');
    }finally{await fs.close(to);}
  }finally{await fs.close(from);}
}

// Request the user's consent once for the group. A dismissed picker is
// distinct from a failed write. Count only fully copied images.
export async function saveGenerated(context:common.UIAbilityContext,uris:string[]):Promise<number>{
  const files:string[]=[];
  const options:photoAccessHelper.PhotoCreationConfig[]=[];
  const stamp=String(Date.now());
  for(const uri of uris){
    try{
      files.push(await generatedFile(context,uri));
      options.push({title:'PANG-'+stamp+'-'+String(files.length),fileNameExtension:'png',photoType:photoAccessHelper.PhotoType.IMAGE});
    }catch(_){}
  }
  if(!files.length)return 0;
  const library=photoAccessHelper.getPhotoAccessHelper(context);
  try{
    const targets=await library.showAssetsCreationDialog(files.map((path:string)=>fileUri.getUriFromPath(path)),options);
    if(!targets.length)return -1;
    if(targets.length!==files.length||targets.some((target:string)=>!target)||new Set(targets).size!==files.length)throw Error('Unexpected photo destinations');
    let saved=0;
    for(let index=0;index<files.length;index++){
      try{await copyAsset(files[index],targets[index]);saved++;}catch(_){}
    }
    return saved;
  }finally{await library.release();}
}
