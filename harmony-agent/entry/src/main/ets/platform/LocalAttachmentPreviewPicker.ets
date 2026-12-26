// Actual explicit system DocumentViewPicker selection only; never invokes send/import/workspace.
import { picker, fileIo as fs, fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { ATTACHMENT_MAX_SINGLE_BYTES, ATTACHMENT_PREFIX_BYTES, AttachmentPreviewSelection, SelectionResult } from '../core/attachment/selectedAttachmentPreview';
import { localDocumentPreviewName } from '../core/attachment/localDocumentPreview';

/** The exact URI exists only inside this operation. No URI/path, raw content, FD,
 * full decode, media gallery, write or copy is returned. Prefix bytes are wiped after validation.
 */
export async function chooseLocalAttachmentPreview(context:common.UIAbilityContext,
  selection:AttachmentPreviewSelection, generation:number, stillCurrent:()=>boolean):Promise<SelectionResult> {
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
    if(!stillCurrent())return 'stale';
    const file=fs.openSync(uri,fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const before=fs.statSync(file.fd),size=before.size;
      if(!before.isFile()||!Number.isSafeInteger(size)||size<=0||size>ATTACHMENT_MAX_SINGLE_BYTES)return 'rejected';
      const header=new Uint8Array(Math.min(size,ATTACHMENT_PREFIX_BYTES));
      try{
        let offset=0;
        while(offset<header.length){
          if(!stillCurrent())return 'stale';
          const chunk=new ArrayBuffer(header.length-offset);
          try{
            const n=fs.readSync(file.fd,chunk,{offset:offset});
            if(!Number.isSafeInteger(n)||n<=0||n>chunk.byteLength)return 'rejected';
            header.set(new Uint8Array(chunk,0,n),offset);offset+=n;
          }finally{new Uint8Array(chunk).fill(0);}
        }
        const after=fs.statSync(file.fd);
        if(!after.isFile()||after.size!==size||after.mtime!==before.mtime||
          after.ctime!==before.ctime||after.ino!==before.ino)return 'rejected';
        if(!stillCurrent())return 'stale';
        // Existing metadata preflight snapshots only inert fields, not the prefix.
        return selection.complete(generation,[{displayName:name.displayName,mimeType:name.expectedMime,sizeBytes:size,header:header}]);
      }finally{header.fill(0);}
    }finally{fs.closeSync(file);}
  }catch(_){
    // Never expose raw filesystem/provider errors, paths, or selected URI.
    return stillCurrent()?'rejected':'stale';
  }
}
