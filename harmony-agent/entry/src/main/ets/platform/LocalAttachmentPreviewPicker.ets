// Actual explicit system DocumentViewPicker selection only; never invokes send/import/workspace.
import { picker, fileIo as fs, fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { AttachmentPreviewSelection } from '../core/attachment/selectedAttachmentPreview';
import { localDocumentPreviewName } from '../core/attachment/localDocumentPreview';
import { LocalAttachmentPickerResult, LocalAttachmentReadHandle, LocalAttachmentStat, normalizeLocalAttachmentInode, previewSingleLocalHandle } from '../core/attachment/localAttachmentRead';

/** Failed native close has unknown descriptor state. Do not retry the old descriptor or open
 * another one in this process. Neither a path nor a file handle is retained here. */
export class LocalAttachmentPreviewSafety {
  static cleanupUncertain:boolean=false;
}

class NativeLocalAttachmentHandle implements LocalAttachmentReadHandle {
  private file:fs.File;
  constructor(file:fs.File){this.file=file;}
  stat():LocalAttachmentStat{
    const value=fs.statSync(this.file.fd);
    return {size:value.size,mtime:value.mtime,ctime:value.ctime,inode:normalizeLocalAttachmentInode(value.ino),
      local:value.location===fs.LocationType.LOCAL,regular:value.isFile()};
  }
  readPrefix(buffer:ArrayBuffer):number{return fs.readSync(this.file.fd,buffer,{offset:0,length:buffer.byteLength});}
  close():void{fs.closeSync(this.file);}
}

export async function chooseLocalAttachmentPreview(context:common.UIAbilityContext,
  selection:AttachmentPreviewSelection, generation:number, stillCurrent:()=>boolean):Promise<LocalAttachmentPickerResult> {
  if(LocalAttachmentPreviewSafety.cleanupUncertain)return 'cleanup-failed';
  if(!stillCurrent())return 'stale';
  try{
    const options=new picker.DocumentSelectOptions();
    options.maxSelectNumber=1;
    options.fileSuffixFilters=['.png','.jpg','.jpeg','.webp','.pdf','.txt','.md','.csv'];
    const selected=await new picker.DocumentViewPicker(context).select(options);
    if(!stillCurrent())return 'stale';
    if(selected.length===0)return selection.complete(generation,[]);
    if(selected.length!==1)return 'rejected';
    const uri=selected[0], name=localDocumentPreviewName(uri);
    if(!name)return 'rejected';
    const parsed=new fileUri.FileUri(uri);
    if(parsed.isRemoteUri()||parsed.name!==name.displayName)return 'rejected';
    // If the official LOCAL read check cannot accept this system picker URI, reject.
    // Never translate the URI to a path or fall back to another source.
    if(!fs.accessSync(uri,fs.AccessModeType.READ,fs.AccessFlagType.LOCAL)||!stillCurrent())return 'rejected';
    const file=fs.openSync(uri,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    const result=previewSingleLocalHandle(new NativeLocalAttachmentHandle(file),name,selection,generation,stillCurrent);
    if(result==='cleanup-failed')LocalAttachmentPreviewSafety.cleanupUncertain=true;
    return result;
  }catch(_){return stillCurrent()?'rejected':'stale';}
}
