// Adapted from ui/app/composer/ReferenceCatalog.kt and data/db/ConversationDao.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { propagateCancellation } from '../../operationCancellation';
import type { ChatTurn, Conversation } from '../../conversations';
import type { AttachmentShelf } from './chatAttachments';
import { attachmentAlias, validAttachment } from './attachmentKeys';
import { isFolderReference } from './chatPaths';

function fileKey(key:string):boolean{
  return typeof key==='string'&&validAttachment(key)&&!isFolderReference(key);
}

// The UI turn takes precedence even when its user side was just deleted.
// Only the selected conversation's user attachment list is authoritative.
// Do not parse summaries, assistant answers or quoted prompts as file paths.
export function referenceAttachments53(pending:string[],current:Conversation,visible:ChatTurn[]):string[]{
  const result:string[]=[],seen=new Set<string>(),loaded=new Set<string>();
  function add(keys?:string[]):void{
    for(const key of keys||[]){
      if(!fileKey(key))continue;
      const alias=attachmentAlias(key);
      if(!seen.has(alias)){seen.add(alias);result.push(key);}
    }
  }
  add(pending);
  for(const turn of visible){
    loaded.add(turn.id);
    if(!turn.deletedUser)add(turn.attachments);
  }
  if(current.id){
    for(let i=current.turns.length-1;i>=0;i--){
      const turn=current.turns[i];
      if(!loaded.has(turn.id)&&!turn.deletedUser)add(turn.attachments);
    }
  }
  return result;
}

// Call again with a fresh list at submission, not just when opening the menu.
export async function availableAttachment53(shelf:AttachmentShelf,owner:string,keys:string[],key:string):Promise<boolean>{
  if(!owner.trim()||!fileKey(key)||!keys.includes(key))return false;
  try{
    if(shelf.readable)return await shelf.readable(owner,key);
    if(shelf.bytes){
      const bytes=await shelf.bytes(owner,key);
      return Number.isSafeInteger(bytes)&&bytes>=0;
    }
    await shelf.read(owner,key,0,1,0);
    return true;
  }catch(error){propagateCancellation(error);return false;}
}
