// Ported from agent/roleplay/CharacterQr.kt and ui/screens/skills/SkillShareDialog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { image } from '@kit.ImageKit';
import { common, wantConstant } from '@kit.AbilityKit';
import { fileIo as fs, fileUri } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { OfflineQr } from '../core/eta/offlineQr';

export async function qrPixelMap(qr:OfflineQr):Promise<image.PixelMap>{
  const width=(qr.side+8)*5;
  const rgba=new Uint8Array(width*width*4);
  rgba.fill(255);
  for(let row=0;row<qr.side;row++){
    for(let col=0;col<qr.side;col++){
      if(!qr.modules[row*qr.side+col])continue;
      for(let y=0;y<5;y++)for(let x=0;x<5;x++){
        const offset=(((row+4)*5+y)*width+(col+4)*5+x)*4;
        rgba[offset]=0;rgba[offset+1]=0;rgba[offset+2]=0;
      }
    }
  }
  return image.createPixelMap(rgba.buffer as ArrayBuffer,{size:{width,height:width},
    srcPixelFormat:image.PixelMapFormat.RGBA_8888,pixelFormat:image.PixelMapFormat.RGBA_8888});
}

export async function qrPng(bitmap:image.PixelMap):Promise<Uint8Array>{
  const packer=image.createImagePacker();
  try{
    const png=await packer.packToData(bitmap,{format:'image/png',quality:100});
    if(!png?.byteLength)throw Error('QR empty');
    return new Uint8Array(png);
  }
  finally{await packer.release();}
}

// The receiving app receives only this one generated PNG. Keep the local
// cache until the ability returns, never reuse a user-controlled filename.
export async function shareQrPng(context:common.UIAbilityContext,bitmap:image.PixelMap):Promise<void>{
  const bytes=await qrPng(bitmap);
  const path=context.cacheDir+'/offline-qr-'+util.generateRandomUUID(true)+'.png';
  const file=await fs.open(path,fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC|fs.OpenMode.NOFOLLOW);
  try{
    try{
      let pos=0;
      while(pos<bytes.byteLength){
        const n=await fs.write(file.fd,bytes.buffer.slice(pos));
        if(!Number.isSafeInteger(n)||n<=0||n>bytes.byteLength-pos)throw Error('QR incomplete');
        pos+=n;
      }
      await fs.fsync(file.fd);
    }finally{await fs.close(file);}
    await context.startAbilityForResult({action:'ohos.want.action.sendData',uri:fileUri.getUriFromPath(path),
      type:'image/png',flags:wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION});
  }finally{await fs.unlink(path);}
}
