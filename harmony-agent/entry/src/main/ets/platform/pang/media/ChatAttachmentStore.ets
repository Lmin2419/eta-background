import { ShareFile } from '../../../core/pang/shell/incomingShare';
// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentShelf.kt,
// agent/media/AgentModelImageEncoder.kt and ui/components/AgentChatFileAttachments.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { camera, cameraPicker } from '@kit.CameraKit';
import { fileIo as fs, fileUri, picker } from '@kit.CoreFileKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { image } from '@kit.ImageKit';
import { utf8Bytes } from '../../Utf8';
import { pdfAttachment } from '../../PdfDevice';
import { zlib,BusinessError } from '@kit.BasicServicesKit';
import { DocumentIssue } from '../../../core/pang/media/documentIssue';
import { readOffice,OfficeCodec } from '../../../core/pang/media/officeReader';
import { readDelimited,readTextLines,DocumentQuery } from '../../../core/pang/media/tableReader';
import { util } from '@kit.ArkTS';
import { attachmentPath,pickedAttachmentPath,folderManifest,folderReference,FolderItem,isFolderReference,AttachmentKind, AttachmentPage, AttachmentShelf, AttachmentUnavailableError, MAX_DOCUMENT_BYTES } from '../../../core/pang/media/chatAttachments';
import { cancelledSelection, AttachmentPickError, AttachmentCleanupError, discardAttachmentBatch, stageAttachmentSelection } from '../../../core/pang/media/attachmentBatch';
import { attachmentExt, attachmentAlias, attachmentKey, isChatImage, isTextDocument, MAX_IMAGES } from '../../../core/pang/media/attachmentKeys';

function checkPhotoSize(size:image.Size):void{
  if(!Number.isSafeInteger(size.width)||!Number.isSafeInteger(size.height)||size.width<=0||size.height<=0){
    throw Error('图片读取失败');
  }
}

async function encodePhoto(path:string,budget:number):Promise<string>{
  const source=image.createImageSource(path);
  try{
    const size=(await source.getImageInfo()).size;
    checkPhotoSize(size);
    const scale=Math.min(1,7680/Math.max(size.width,size.height),Math.sqrt(8000000/(size.width*size.height)));
    const pixels=await source.createPixelMap({desiredSize:{
      width:Math.max(1,Math.floor(size.width*scale)),height:Math.max(1,Math.floor(size.height*scale))
    }});
    try{
      for(let quality=95;quality>=35;quality-=15){
        const packer=image.createImagePacker();
        try{
          const bytes=await packer.packToData(pixels,{format:'image/jpeg',quality:quality});
          if(!bytes.byteLength)throw Error('图片编码失败');
          if(bytes.byteLength<=budget){
            const encoded=await new util.Base64Helper().encodeToString(new Uint8Array(bytes));
            if(!encoded)throw Error('图片编码失败');
            return 'data:image/jpeg;base64,'+encoded;
          }
        }catch(_){throw Error('图片编码失败');}
        finally{try{await packer.release();}catch(_){}}
      }
      throw Error('图片过大，请缩小后再试');
    }finally{try{await pixels.release();}catch(_){}}
  }finally{try{await source.release();}catch(_){}}
}

/** Copy the temporary grant into our private shelf before exposing a draft reference.
 * The input URI is never a filename, a stored message field or a model argument. */
async function copySelection(uri:string,path:string):Promise<void>{
  if(!uri.startsWith('file://'))throw Error('附件不可用');
  try{
    const file=await fs.open(uri,fs.OpenMode.READ_ONLY);
    try{
      const stat=await fs.stat(file.fd);
      if(!stat.isFile()||!Number.isSafeInteger(stat.size)||stat.size<0||stat.size>MAX_DOCUMENT_BYTES)throw Error('请选择不超过 50 MB 的文件');
      const target=await fs.open(path,fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.NOFOLLOW|fs.OpenMode.TRUNC);
      try{
        let copied=0;
        const buffer=new ArrayBuffer(256*1024);
        while(true){
          const count=await fs.read(file.fd,buffer);
          if(count===0)break;
          if(!Number.isSafeInteger(count)||count<0||count>buffer.byteLength||count>stat.size-copied){
            throw Error('附件已变化，请重新选择');
          }
          copied+=count;
          let written=0;
          while(written<count){
            const n=await fs.write(target.fd,buffer.slice(written,count));
            if(!Number.isSafeInteger(n)||n<=0||n>count-written)throw Error('附件写入失败');
            written+=n;
          }
        }
        if(copied!==stat.size)throw Error('附件已变化，请重新选择');
        await fs.fsync(target.fd);
        if((await fs.stat(target.fd)).size!==copied)throw Error('附件写入失败');
      }finally{await fs.close(target);}
    }finally{await fs.close(file);}
  }catch(_){throw Error('附件复制失败，请检查文件和可用空间');}
}

export class DocumentCodec implements OfficeCodec {
  decode(bytes:Uint8Array):string{
    const encoding=bytes[0]===255&&bytes[1]===254?'utf-16le':bytes[0]===254&&bytes[1]===255?'utf-16be':'utf-8';
    return util.TextDecoder.create(encoding,{fatal:true}).decodeToString(bytes);
  }
  async inflateRaw(bytes:Uint8Array,size:number):Promise<Uint8Array>{
    try{
      const zip=await zlib.createZip();
      const buffer=new ArrayBuffer(size+1);
      const stream:zlib.ZStream={nextIn:bytes.byteOffset===0&&bytes.byteLength===bytes.buffer.byteLength?bytes.buffer:bytes.slice().buffer,availableIn:bytes.length,nextOut:buffer,availableOut:buffer.byteLength};
      if(await zip.inflateInit2(stream,-15)!==zlib.ReturnStatus.OK)throw Error('文档解压失败');
      try{
        const status=await zip.inflate(stream,zlib.CompressFlushMode.FINISH);
        // 系统不改传进去的对象，解了多少要另外问。
        const done=await zip.getZStream();
        if(status!==zlib.ReturnStatus.STREAM_END||done.totalOut!==size||done.totalIn!==bytes.length)throw Error('文档大小不符');
        return new Uint8Array(buffer,0,size);
      }finally{await zip.inflateEnd(stream);}
    }catch(_){throw Error('文档解压失败');}
  }
}
function checkDocumentActive(active?:()=>boolean):void{
  if(active&&!active())throw Error('CANCELLED');
}
async function documentBytes(path:string,size:number,active?:()=>boolean):Promise<Uint8Array>{
  checkDocumentActive(active);
  if(size<=0||size>MAX_DOCUMENT_BYTES)throw Error('文档大小无效');
  try{
    const file=await fs.open(path,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      checkDocumentActive(active);
      const result=new Uint8Array(size),chunk=new ArrayBuffer(Math.min(size,256*1024));
      let offset=0;
      while(offset<size){
        const count=await fs.read(file.fd,chunk);
        checkDocumentActive(active);
        if(!Number.isSafeInteger(count)||count<=0||count>chunk.byteLength||offset+count>size)throw Error('文档读取失败');
        result.set(new Uint8Array(chunk,0,count),offset);offset+=count;
      }
      if(await fs.read(file.fd,chunk)!==0)throw Error('附件已变化，请重新选择');
      checkDocumentActive(active);
      return result;
    }finally{await fs.close(file);}
  }catch(_){checkDocumentActive(active);throw new AttachmentUnavailableError('附件不可用，请重新选择');}
}

export class ChatAttachmentStore implements AttachmentShelf {
  private context:common.UIAbilityContext;
  private report:(stage:string)=>void;
  constructor(context:common.UIAbilityContext,report:(stage:string)=>void=()=>{}){
    this.context=context;
    this.report=report;
  }
  private checkedSelection(uris:string[]):string[]{
    if(!Array.isArray(uris)||uris.some((uri:string)=>typeof uri!=='string'||!uri.trim())){
      throw Error('Invalid picker result');
    }
    return uris;
  }
  private root(owner:string):string{
    if(!/^(?:role_)?[a-zA-Z0-9_-]{1,128}$/.test(owner))throw Error('会话标识无效');
    return this.context.filesDir+'/chat-attachments/'+owner;
  }
  private path(owner:string,key:string):string{return this.root(owner)+'/'+attachmentAlias(key);}
  thumbnail(owner:string,key:string):string{return fileUri.getUriFromPath(this.path(owner,key));}
  notice(key:string):string{
    try{return this.context.resourceManager.getStringByNameSync(key)||'附件选择失败，请重新选择';}
    catch(_){return '附件选择失败，请重新选择';}
  }
  async fork(source:string,destination:string,key:string):Promise<void>{
    if(source===destination)throw Error('Invalid fork');
    await this.bytes(source,key);
    const path=this.path(destination,key),directory=this.root(destination);
    if(!await fs.access(directory))await fs.mkdir(directory,true);
    if(await fs.access(path))throw Error('Existing attachment');
    try{await copySelection(this.thumbnail(source,key),path);}
    catch(error){await this.remove(destination,key);throw error as Error;}
  }
  async readable(owner:string,key:string):Promise<boolean>{
    await this.bytes(owner,key);
    const file=await fs.open(this.path(owner,key),fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const info=await fs.stat(file.fd);
      return info.isFile()&&Number.isSafeInteger(info.size)&&info.size>=0;
    }finally{await fs.close(file);}
  }
  async bytes(owner:string,key:string):Promise<number>{
    const info=await fs.lstat(this.path(owner,key));
    if(!info.isFile()||info.isSymbolicLink())throw new AttachmentUnavailableError('Missing file');
    return info.size;
  }
  private async snapshotFolder(owner:string,uri:string,workspace:boolean):Promise<string[]>{
    const name=workspace?'workspace':new fileUri.FileUri(uri).name;
    const entries:FolderItem[]=[];
    const names=await fs.listFile(uri);
    for(const entry of names){
      if(!entry||entry==='.'||entry==='..'||/[\/\\\x00-\x1f]/.test(entry))continue;
      if(workspace&&(entry.startsWith('.')||/^MEMORY(?:-role-.*)?\.md$/i.test(entry)))continue;
      const child=uri+'/'+(workspace?entry:encodeURIComponent(entry));
      const item=await fs.lstat(child);
      if(!item.isSymbolicLink()&&(item.isDirectory()||item.isFile())){
        entries.push({name:entry,directory:item.isDirectory(),bytes:item.size});
      }
    }
    const bytes=utf8Bytes(folderManifest(name,entries));
    const key=folderReference(util.generateRandomUUID(),name);
    const dir=this.root(owner);
    if(!await fs.access(dir))await fs.mkdir(dir,true);
    try{
      const output=await fs.open(this.path(owner,key),fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW);
      try{
        let offset=0;
        while(offset<bytes.length){
          const copied=await fs.write(output.fd,bytes.buffer.slice(offset));
          if(!Number.isSafeInteger(copied)||copied<=0||copied>bytes.length-offset)throw Error('write');
          offset+=copied;
        }
        await fs.fsync(output.fd);
        if((await fs.stat(output.fd)).size!==bytes.length)throw Error('length');
      }finally{await fs.close(output);}
    }catch(failure){
      await this.remove(owner,key);
      throw failure as Error;
    }
    return [key];
  }
  async selectPath(owner:string,request:string|null,directory?:string):Promise<string[]>{
    const wanted=request===null?null:attachmentPath(request);
    if(request!==null&&!wanted)throw new AttachmentPickError(this.notice('state_ui_please_enter_a_valid_absolute_path_6afeb4'));
    try{
      let target='';
      if(wanted?.workspace!==undefined){
        target=this.context.filesDir+'/workspace'+(wanted.workspace?'/'+wanted.workspace:'');
      }else{
        const options=new picker.DocumentSelectOptions();
        options.selectMode=request===null?picker.DocumentSelectMode.FOLDER:picker.DocumentSelectMode.MIXED;
        options.maxSelectNumber=1;
        const initial=wanted?.pickerDirectory||directory;
        if(initial)options.defaultFilePathUri=initial;
        const picked=this.checkedSelection(await new picker.DocumentViewPicker(this.context).select(options));
        if(!picked.length)return [];
        if(picked.length!==1)throw Error('Invalid picker result');
        try{target=pickedAttachmentPath(picked[0],request);}
        catch(_){throw new AttachmentPickError(this.notice('state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e'));}
      }
      const stat=await fs.lstat(target);
      if(stat.isSymbolicLink()||(!stat.isFile()&&!stat.isDirectory())){
        throw new AttachmentPickError(this.notice('state_ui_only_supports_normal_files_and_folders_4adea0'));
      }
      if(request===null&&!stat.isDirectory())throw new AttachmentPickError(this.notice('state_ui_the_selected_project_type_does_not_match_3a5c49'));
      if(stat.isDirectory())return await this.snapshotFolder(owner,target,wanted?.workspace!==undefined);
      const uri=wanted?.workspace!==undefined?fileUri.getUriFromPath(target):target;
      return await this.receive(owner,[{uri,image:false}]);
    }catch(error){
      if(cancelledSelection(error))return [];
      this.report(request===null?'attachment.folder.select':'attachment.path.select');
      if(error instanceof AttachmentPickError||error instanceof AttachmentCleanupError)throw error as Error;
      const code=(error as BusinessError)?.code;
      const key=code===13900002?'state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e':
        code===13900013||code===201?'capability_import_denied':code===13900028?'capability_import_insufficient_storage':
        code===13900110?'state_ui_path_verification_timed_out_please_try_again_703687':'capability_import_failed';
      throw new AttachmentPickError(this.notice(key));
    }
  }
  private async selectedUris(kind:AttachmentKind,capture:string,directory?:string):Promise<string[]>{
    if(kind==='image')return this.choosePhotos(MAX_IMAGES);
    try{
      if(kind==='file'){
        const options=new picker.DocumentSelectOptions();
        if(directory)options.defaultFilePathUri=directory;
        // DocumentSelectOptions defaults to unlimited on our API 23+ targets.
        return this.checkedSelection(await new picker.DocumentViewPicker(this.context).select(options));
      }
      const target=fileUri.getUriFromPath(capture);
      const file=await fs.open(capture,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.NOFOLLOW|fs.OpenMode.TRUNC);
      await fs.close(file);
      const profile:cameraPicker.PickerProfile={cameraPosition:camera.CameraPosition.CAMERA_POSITION_BACK,saveUri:target};
      const result=await cameraPicker.pick(this.context,[cameraPicker.PickerMediaType.PHOTO],profile);
      if(result.resultCode!==0||result.resultUri!==target)throw Error('拍照失败');
      return [target];
    }catch(e){
      if(cancelledSelection(e))return [];
      const code=(e as BusinessError)?.code;
      const denied=code===201||code===13900013;
      this.report('attachment.'+kind+(denied?'.denied':'.pick'));
      if(denied)throw new AttachmentPickError(this.notice('chat51_picker_denied'));
      if(kind==='camera'){
        const missing=code===16000001||code===16000019||code===801;
        throw new AttachmentPickError(this.notice(missing?'attachment_camera_missing':'attachment_camera_failed'));
      }
      throw new AttachmentPickError(this.notice('chat51_picker_failed'));
    }
  }
  private async choosePhotos(max:number):Promise<string[]>{
    try{
      const options=new photoAccessHelper.PhotoSelectOptions();
      options.MIMEType=photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
      options.maxSelectNumber=max;
      const uris=this.checkedSelection((await new photoAccessHelper.PhotoViewPicker().select(options)).photoUris);
      if(uris.length>max)throw Error('Invalid picker result');
      return uris;
    }catch(e){
      if(cancelledSelection(e))return [];
      const code=(e as BusinessError)?.code;
      const denied=code===201||code===13900013;
      this.report(denied?'attachment.image.denied':'attachment.image.pick');
      throw new AttachmentPickError(denied?this.notice('chat51_picker_denied'):'图片选择失败，请重新选择');
    }
  }
  async portrait(owner:string):Promise<string>{
    const uris=await this.choosePhotos(1);
    if(!uris.length)return '';
    const selected:ShareFile={uri:uris[0],image:true};
    const keys=await this.copyFiles(owner,[selected],false);
    return keys[0]||'';
  }
  async select(owner:string,kind:AttachmentKind,directory?:string):Promise<string[]>{
    const capture=kind==='camera'?this.context.cacheDir+'/'+util.generateRandomUUID()+'.jpg':'';
    return stageAttachmentSelection(async():Promise<string[]>=>{
      const uris=await this.selectedUris(kind,capture,directory);
      if(!uris.length)return [];
      const files:ShareFile[]=uris.map((uri:string):ShareFile=>({uri,image:kind!=='file'}));
      return this.copyFiles(owner,files,kind==='camera');
    },(key:string):Promise<void>=>this.remove(owner,key),kind==='camera'?async():Promise<void>=>{
      if(await fs.access(capture))await fs.unlink(capture);
    }:undefined);
  }
  receive(owner:string,files:ShareFile[]):Promise<string[]>{return this.copyFiles(owner,files,false);}
  private async copyFiles(owner:string,files:ShareFile[],camera:boolean):Promise<string[]>{
    const keys:string[]=[];
    let readingImage=false;
    try{
      const dir=this.root(owner);
      if(!await fs.access(dir))await fs.mkdir(dir,true);
      for(const file of files){
        readingImage=file.image;
        const uri=file.uri;
        const key=attachmentKey(util.generateRandomUUID(),camera?'photo.jpg':new fileUri.FileUri(uri).name,file.image);
        keys.push(key);
        const path=this.path(owner,key);
        await copySelection(uri,path);
        if(isChatImage(key)){
          const source=image.createImageSource(path);
          try{checkPhotoSize((await source.getImageInfo()).size);}finally{try{await source.release();}catch(_){}}
        }
      }
      return keys;
    }catch(error){
      if(!cancelledSelection(error))this.report(readingImage?'attachment.image.copy':'attachment.file.copy');
      await discardAttachmentBatch(keys,(key:string):Promise<void>=>this.remove(owner,key));
      if(cancelledSelection(error))return [];
      if(readingImage)throw Error(this.notice('state_ui_unable_to_read_this_image_please_try_again_or_us_d94978'));
      throw Error('附件读取失败，请检查文件格式及大小（最多 50 MB）');
    }
  }
  async read(owner:string,key:string,offset:number,budget:number,imageLimit:number,query:DocumentQuery={},active?:()=>boolean):Promise<AttachmentPage>{
    checkDocumentActive(active);
    const path=this.path(owner,key);
    let bytes=0;
    try{
      const stat=await fs.stat(path);
      if(!stat.isFile())throw Error('附件不可用');
      bytes=stat.size;
    }catch(_){checkDocumentActive(active);throw new AttachmentUnavailableError('附件不可用，请重新选择');}
    checkDocumentActive(active);
    try{
      if(!Number.isSafeInteger(bytes)||bytes<=0)throw new DocumentIssue('invalid');
      if(bytes>MAX_DOCUMENT_BYTES)throw new DocumentIssue('large');
      if(isChatImage(key))return {text:'',image:imageLimit>0?await encodePhoto(path,imageLimit):this.thumbnail(owner,key)};
      const ext=attachmentExt(key),codec=new DocumentCodec();
      if(ext==='pdf')return await pdfAttachment(path,bytes,query,offset,budget,imageLimit);
      if(['docx','pptx','xlsx'].includes(ext))return await readOffice(await documentBytes(path,bytes,active),ext,query,offset,budget,codec);
      if(isTextDocument(key)||isFolderReference(key)){
        const text=codec.decode(await documentBytes(path,bytes,active));
        if(ext==='csv'||ext==='tsv')return readDelimited(text,ext,query,offset,budget);
        return readTextLines(text,query,offset,budget);
      }
      return {text:'',bytes:bytes,opaque:true};
    }catch(error){
      checkDocumentActive(active);
      if(error instanceof AttachmentUnavailableError)throw new AttachmentUnavailableError('附件不可用，请重新选择');
      if(error instanceof DocumentIssue)throw new DocumentIssue(error.reason);
      throw Error('附件不可用，请重新选择');
    }
  }
  async remove(owner:string,key:string):Promise<void>{
    const path=this.path(owner,key);
    try{
      if(await fs.access(path))await fs.unlink(path);
    }catch(_){throw new AttachmentCleanupError();}
  }
}
