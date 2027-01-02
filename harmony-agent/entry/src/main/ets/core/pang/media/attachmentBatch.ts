// The caller can publish the keys only once every private copy has passed
// validation and the temporary camera grant has been released.
import { operationCancelled } from '../../operationCancellation';
export function cancelledSelection(error:unknown):boolean{return operationCancelled(error);}
export class AttachmentPickError extends Error {}
export class AttachmentCleanupError extends Error {
  constructor(){super('未能清理临时附件，请检查存储空间后重试');}
}
export async function discardAttachmentBatch(keys:string[],remove:(key:string)=>Promise<void>):Promise<void>{
  let incomplete=false;
  for(const key of keys){
    try{await remove(key);}catch(_){incomplete=true;}
  }
  if(incomplete)throw new AttachmentCleanupError();
}

export async function stageAttachmentSelection(copy:()=>Promise<string[]>,remove:(key:string)=>Promise<void>,
  releaseCapture?:()=>Promise<void>):Promise<string[]>{
  let keys:string[]=[];
  try{
    keys=await copy();
    return keys;
  }catch(error){
    if(cancelledSelection(error))return [];
    if(error instanceof AttachmentCleanupError||error instanceof AttachmentPickError)throw error;
    // The picker may include a full URI in its exception. Do not place it
    // in a persisted error, diagnostics, or the conversation.
    throw Error('附件读取失败，请检查文件格式及大小（最多 50 MB）');
  }finally{
    if(releaseCapture){
      try{await releaseCapture();}
      catch(_){
        await discardAttachmentBatch(keys,remove);
        throw new AttachmentCleanupError();
      }
    }
  }
}
