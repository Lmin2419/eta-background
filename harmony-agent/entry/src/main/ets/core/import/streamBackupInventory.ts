// Android EtaBackupJsonStreams.kt / EtaBackupValidation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, object } from '../eta/protocol/providerTypes';
import { BackupJsonStream } from '../pang/data/backupJsonStream';
import { MAX_BACKUP_BYTES, BackupSource } from '../pang/data/backupEncryption';
import { BackupInventoryResult, restoreInventory } from './backupInventory';

function invalid():never { throw Error('INVALID_BACKUP'); }
function row(value:unknown):JsonObject { return object(value)||invalid(); }
function checkedString(value:unknown):string {
  if(typeof value!=='string')invalid();
  return ''; // Only the type matters. Do not retain names or message text.
}

/** Project only the fields needed for the same ownership, selection, ID and
 * ordinal checks as restoreInventory. Arrays may precede their parent rows.
 * No credentials, image bytes, memory or message bodies belong in the index. */
function relation(key:string,value:unknown):JsonObject {
  const data=row(value);
  switch(key){
    case 'conversationGroups':return {id:data.id,name:checkedString(data.name)};
    case 'conversations':return {id:data.id,group_id:data.group_id,title:checkedString(data.title)};
    case 'messages':return {id:data.id,conversationId:data.conversationId,sortIndex:data.sortIndex,
      type:checkedString(data.type),content:checkedString(data.content)};
    case 'contextCheckpoints':return {conversationId:data.conversationId};
    case 'characters':return {id:data.id};
    case 'assets':return {characterId:data.characterId};
    case 'providers':{
      const provider={id:row(data.provider).id};
      if(data.models===undefined)return {provider};
      if(!Array.isArray(data.models))invalid();
      return {provider,models:data.models.map((model:unknown)=>{
        const item=row(model);
        return {id:item.id,providerId:item.providerId};
      })};
    }
    default:return invalid();
  }
}

const lists=['providers','conversationGroups','conversations','messages','contextCheckpoints'];
const roleLists=['characters','assets'];
const headerKeys=['format','schemaVersion','exportedAt','catalogRevision','selectedProviderId','selectedModelId'];

/** Inspect an Android JSON file one record at a time, even when larger than
 * the legacy Harmony snapshot. No journal, credential store or restore port. */
export async function inspectAndroidInventory(source:BackupSource,decode:(bytes:Uint8Array,more:boolean)=>string,
    current:()=>boolean):Promise<BackupInventoryResult|null>{
  if(!Number.isSafeInteger(source.length)||source.length<=0)return {status:'invalid'};
  if(source.length>MAX_BACKUP_BYTES)return {status:'too-large'};
  const header:JsonObject={},roles:JsonObject={},rows=new Map<string,JsonObject[]>();
  for(const key of lists.concat(roleLists))rows.set(key,[]);
  const stream=new BackupJsonStream(async(key,value,inRoles)=>{
    if((inRoles?roleLists:lists).includes(key)){
      rows.get(key)!.push(relation(key,value));
    }else if(!inRoles){
      if(headerKeys.includes(key))header[key]=value;
      if(key==='conversationState'&&value!=null){
        const state=row(value);
        header.conversationState={id:state.id,selectedConversationId:state.selectedConversationId};
      }
      if(key==='roleplay'&&value!=null){
        row(value);
        header.roleplay=roles;
      }
    }
  });
  try{
    for(let offset=0;offset<source.length;){
      if(!current())return null;
      const count=Math.min(65536,source.length-offset);
      const bytes=await source.read(offset,count);
      if(!current())return null;
      if(bytes.length!==count)invalid();
      offset+=count;
      await stream.feed(decode(bytes,offset<source.length));
    }
    stream.finish();
    if(!current())return null;
    if(header.format!=='eta-backup'||typeof header.schemaVersion!=='number'||!Number.isSafeInteger(header.schemaVersion)||
        header.schemaVersion<1||header.schemaVersion>6)return {status:'unsupported'};
    for(const key of lists)if(stream.hasField(key))header[key]=rows.get(key);
    for(const key of roleLists)if(stream.hasField(key,true))roles[key]=rows.get(key);
    return restoreInventory(header);
  }catch(_){return current()?{status:'invalid'}:null;}
}
