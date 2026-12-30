// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/ArtifactExport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common,wantConstant } from '@kit.AbilityKit';
import { image } from '@kit.ImageKit';
import { fileIo as fs,fileUri } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { exportKind,validateCapture } from '../core/pang/data/artifactExport49';
import { ReplyArtifact } from '../core/pang/data/artifactHistory49';
import { utf8Bytes } from './Utf8';
import { saveBinary } from './DataFiles';

async function chartBytes(ui:UIContext,layer:string):Promise<Uint8Array>{
  const size=ui.getComponentUtils().getRectangleById(layer).size;
  validateCapture(Math.ceil(size.width),Math.ceil(size.height));
  const pixels=await ui.getComponentSnapshot().get(layer);
  try{
    const info=await pixels.getImageInfo();
    validateCapture(info.size.width,info.size.height);
    const packer=image.createImagePacker();
    try{return new Uint8Array(await packer.packToData(pixels,{format:'image/png',quality:100}));}
    finally{await packer.release();}
  }finally{await pixels.release();}
}

export async function exportArtifact(ui:UIContext,item:ReplyArtifact,share:boolean,layer:string):Promise<boolean>{
  const kind=exportKind(item);
  const context=ui.getHostContext() as common.UIAbilityContext;
  const bytes=item.kind==='chart'?await chartBytes(ui,layer):utf8Bytes(item.body);
  if(!bytes.byteLength)throw Error('empty artifact export');
  if(!share)return saveBinary(context,'PANG.'+kind.extension,bytes);
  const path=context.cacheDir+'/pang-artifact-'+util.generateRandomUUID(true)+'.'+kind.extension;
  const file=await fs.open(path,fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
  try{
    try{
      let pos=0;
      while(pos<bytes.byteLength){
        const n=await fs.write(file.fd,bytes.buffer.slice(bytes.byteOffset+pos,bytes.byteOffset+bytes.byteLength));
        if(!Number.isInteger(n)||n<=0||n>bytes.byteLength-pos)throw Error('short artifact share');
        pos+=n;
      }
      await fs.fsync(file.fd);
      const written=await fs.stat(file.fd);
      if(!written.isFile()||written.size!==bytes.byteLength)throw Error('artifact size mismatch');
    }finally{await fs.close(file);}
    await context.startAbilityForResult({action:'ohos.want.action.sendData',uri:fileUri.getUriFromPath(path),
      type:kind.mime,flags:wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION});
    return true;
  }finally{await fs.unlink(path);}
}
