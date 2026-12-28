import { AttachmentShelf } from '../pang/media/chatAttachments';
import { isChatImage } from '../pang/media/attachmentKeys';
import { LocalRole,PangLocalRoleRepository,LocalRoleWriteResult } from './localRoleLibrary';

export function roleThumbnail(shelf:AttachmentShelf|undefined,id:string,key:string|undefined):string{
  if(!shelf||!id||!key||!isChatImage(key))return '';
  try{return shelf.thumbnail('role_'+id,key);}catch{return '';}
}
export async function discardPortrait(shelf:AttachmentShelf|undefined,id:string,key:string|undefined):Promise<void>{
  if(shelf&&id&&key&&isChatImage(key))await shelf.remove('role_'+id,key).catch(()=>{});
}
export async function duplicatePortrait(repository:PangLocalRoleRepository,shelf:AttachmentShelf|undefined,
  record:LocalRole,name:string,id:string):Promise<LocalRoleWriteResult>{
  if(!record.avatarKey)return repository.duplicate(record,name,id);
  const uri=roleThumbnail(shelf,record.id,record.avatarKey);
  if(!shelf?.receive||!uri||!id||id===record.id)throw Error('portrait unavailable');
  const keys=await shelf.receive('role_'+id,[{uri,image:true}]);
  try{
    if(keys.length!==1||!isChatImage(keys[0]))throw Error('invalid portrait');
    return await repository.duplicate(record,name,id,keys[0]);
  }catch(error){
    for(const key of keys)await discardPortrait(shelf,id,key);
    throw error;
  }
}
