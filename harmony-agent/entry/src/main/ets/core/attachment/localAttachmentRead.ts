// Single bounded local preview read contract. No file path, native file API or send operation.
import { ATTACHMENT_MAX_SINGLE_BYTES, ATTACHMENT_PREFIX_BYTES, AttachmentPreviewSelection, SelectedAttachmentMetadata, SelectionResult } from './selectedAttachmentPreview';
import { LocalDocumentName } from './localDocumentPreview';

export type LocalAttachmentPickerResult=SelectionResult|'cleanup-failed';
export interface LocalAttachmentStat {
  size:number; mtime:number; ctime:number; inode:string; local:boolean; regular:boolean;
}
export interface LocalAttachmentReadHandle {
  stat():LocalAttachmentStat;
  readPrefix(buffer:ArrayBuffer):number;
  close():void;
}

/** Native Stat.ino is bigint; only a positive uint64 can identify a regular file. */
export function normalizeLocalAttachmentInode(value:unknown):string {
  return typeof value==='bigint'&&value>0n&&value<=0xffffffffffffffffn?value.toString():'';
}

function validStat(stat:LocalAttachmentStat):boolean {
  return stat.local&&stat.regular&&Number.isSafeInteger(stat.size)&&stat.size>0&&
    stat.size<=ATTACHMENT_MAX_SINGLE_BYTES&&Number.isFinite(stat.mtime)&&
    Number.isFinite(stat.ctime)&&typeof stat.inode==='string'&&/^[1-9][0-9]{0,19}$/.test(stat.inode)&&BigInt(stat.inode)<=0xffffffffffffffffn;
}

/** The handle is already opened by the authorized native picker. One bounded read only;
 * a short read is not retried. Publication is strictly after successful close.
 */
export function previewSingleLocalHandle(handle:LocalAttachmentReadHandle,name:LocalDocumentName,
  selection:AttachmentPreviewSelection,generation:number,stillCurrent:()=>boolean):LocalAttachmentPickerResult {
  let header:Uint8Array|undefined, data:SelectedAttachmentMetadata|undefined;
  let result:LocalAttachmentPickerResult='rejected';
  try {
    try {
      if(!stillCurrent())result='stale';
      else {
        const before=handle.stat();
        if(validStat(before)&&stillCurrent()){
          const raw=new ArrayBuffer(Math.min(before.size,ATTACHMENT_PREFIX_BYTES));
          header=new Uint8Array(raw);
          if(handle.readPrefix(raw)===raw.byteLength&&stillCurrent()){
            const after=handle.stat();
            if(validStat(after)&&before.size===after.size&&before.mtime===after.mtime&&
              before.ctime===after.ctime&&before.inode===after.inode){
              data={displayName:name.displayName,mimeType:name.expectedMime,sizeBytes:before.size,header};
              result='accepted';
            }
          }
        }
      }
    }catch(_){result='rejected';}
    finally{
      // A throw here means cleanup is unconfirmed. Do not retry a possibly released FD.
      try{handle.close();}catch(_){result='cleanup-failed';}
    }
    if(result==='cleanup-failed')return result;
    if(!stillCurrent())return 'stale';
    return result==='accepted'&&data?selection.complete(generation,[data]):result;
  }finally{header?.fill(0);}
}
