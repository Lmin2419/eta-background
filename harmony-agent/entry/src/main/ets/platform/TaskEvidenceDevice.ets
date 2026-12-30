// Harmony adapter for TaskEvidence.kt and TaskEvidenceContent.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {common,wantConstant} from '@kit.AbilityKit';
import {fileIo as fs,fileUri,picker} from '@kit.CoreFileKit';
import {photoAccessHelper} from '@kit.MediaLibraryKit';
import {image} from '@kit.ImageKit';
import {utf8Bytes} from './Utf8';
import {safeWorkspaceName} from '../core/workspace';
import {EvidenceDevice,EvidenceDoc,evidenceBytes} from '../core/pang/tasks/taskEvidence';
import {cleanupOwned} from '../core/pang/tasks/taskStorage';

export class TaskEvidenceDevice implements EvidenceDevice {
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private async path(id:string,create:boolean=false):Promise<string>{
    if(!cleanupOwned('evidence',id))throw Error('Unknown evidence file');
    if(!this.context.filesDir?.trim())throw Error('Evidence directory unavailable');
    const root=this.context.filesDir+'/evidence';
    if(create&&!await fs.access(root))await fs.mkdir(root);
    const dir=await fs.lstat(root);
    if(dir.isSymbolicLink()||!dir.isDirectory())throw Error('Invalid evidence directory');
    const path=root+'/'+id;
    if(create){
      if(await fs.access(path))throw Error('Duplicate evidence file');
    }else{
      const stat=await fs.lstat(path);
      if(stat.isSymbolicLink()||!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<0||stat.size>evidenceBytes)throw Error('Invalid evidence file');
    }
    return path;
  }
  async write(id:string,content:string|Uint8Array):Promise<void>{
    const bytes=typeof content==='string'?utf8Bytes(content):content;
    if(bytes.length>evidenceBytes)throw Error('Invalid copy size');
    const path=await this.path(id,true);
    const file=await fs.open(path,fs.OpenMode.CREATE|fs.OpenMode.NOFOLLOW|fs.OpenMode.WRITE_ONLY);
    try{
      try{
        if(bytes.length&&await fs.write(file.fd,bytes.slice().buffer as ArrayBuffer)!==bytes.length)throw Error('Incomplete copy');
        await fs.fsync(file.fd);
      }finally{await fs.close(file);}
    }catch(_){
      await fs.unlink(path);
      throw Error('Could not write evidence');
    }
  }
  async discard(id:string):Promise<void>{await fs.unlink(await this.path(id));}
  async read(id:string):Promise<string>{return await fs.readText(await this.path(id));}
  async photo(id:string):Promise<string>{return fileUri.getUriFromPath(await this.path(id));}
  async select():Promise<Uint8Array|undefined>{
    const options=new photoAccessHelper.PhotoSelectOptions();
    options.MIMEType=photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
    options.maxSelectNumber=1;
    const result=await new photoAccessHelper.PhotoViewPicker().select(options);
    if(!Array.isArray(result?.photoUris))throw Error('Photo selection unavailable');
    if(!result.photoUris.length)return undefined;
    if(!result.photoUris[0]?.trim())throw Error('Invalid photo selection');
    const file=await fs.open(result.photoUris[0],fs.OpenMode.READ_ONLY);
    try{
      const source=image.createImageSource(file.fd);
      try{
        const info=(await source.getImageInfo()).size;
        if(!Number.isSafeInteger(info.width)||info.width<1||!Number.isSafeInteger(info.height)||info.height<1)throw Error('Invalid image');
        const scale=Math.min(1,1280/Math.max(info.width,info.height));
        const pixel=await source.createPixelMap({desiredSize:{width:Math.max(1,Math.floor(info.width*scale)),
          height:Math.max(1,Math.floor(info.height*scale))}});
        try{
          const packer=image.createImagePacker();
          try{
            const packed=await packer.packToData(pixel,{format:'image/jpeg',quality:82});
            if(!packed?.byteLength||packed.byteLength>evidenceBytes)throw Error('Invalid screenshot size');
            return new Uint8Array(packed);
          }
          finally{await packer.release();}
        }finally{await pixel.release();}
      }finally{await source.release();}
    }finally{await fs.close(file);}
  }
  async open(doc:EvidenceDoc):Promise<'opened'|'choose'|'unavailable'>{
    try{
      const name=safeWorkspaceName(doc.name);
      if(!this.context.filesDir?.trim())return 'unavailable';
      let uri='';
      if(doc.copy)uri=fileUri.getUriFromPath(await this.path(doc.copy));
      else{
        const path=this.context.filesDir+'/workspace/'+name;
        if(await fs.access(path)){
          const stat=await fs.lstat(path);
          if(!stat.isFile()||stat.isSymbolicLink())return 'unavailable';
          uri=fileUri.getUriFromPath(path);
        }else{
          const options=new picker.DocumentSelectOptions();options.maxSelectNumber=1;
          const selected=await new picker.DocumentViewPicker(this.context).select(options);
          if(!selected.length||new fileUri.FileUri(selected[0]).name!==name)return 'choose';
          uri=selected[0];
        }
      }
      if(!uri?.trim())return 'unavailable';
      await this.context.startAbility({action:'ohos.want.action.viewData',uri:uri,type:'text/plain',
        flags:wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION});
      return 'opened';
    }catch(_){return 'unavailable';}
  }
}
