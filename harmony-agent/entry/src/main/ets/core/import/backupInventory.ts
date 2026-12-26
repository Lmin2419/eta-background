// Read-only local backup inventory. Android PANG format reference:
// EtaBackupRepository.kt, EtaBackupValidation.kt, EtaBackupEncryption.kt, EtaBackupJsonStreams.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// No restore, runtime, credential extraction, archive expansion, paths, or password handling.
import { crc32, decodeBase64 } from '../backup';
import { safeWorkspaceName } from '../workspace';
export const BACKUP_PREVIEW_MAX_BYTES=8_000_000;
const MAX_DEPTH=48,MAX_VALUES=250_000,MAX_RECORDS=20_000;
type RecordValue=Record<string,unknown>;
export type BackupContainer='encrypted'|'archive'|'json';
export type BackupFailure='encrypted'|'archive'|'too-large'|'invalid'|'unsupported';
export interface BackupInventoryCounts {
  conversations:number|null; records:number|null; projects:number|null; providers:number|null;
  models:number|null; checkpoints:number|null; characters:number|null; assets:number|null;
  workspaceFiles:number|null; verifiedWorkspaceBytes:number|null;
}
export interface BackupInventory {
  status:'metadata'; source:'pang'|'harmony'; schema:number; counts:BackupInventoryCounts;
}
export interface BackupInventoryUnavailable { status:BackupFailure }
export type BackupInventoryResult=BackupInventory|BackupInventoryUnavailable;

export function backupContainer(prefix:Uint8Array):BackupContainer {
  const magic=[69,84,65,66,65,67,75,33]; // ETABACK!, format signature only
  if(prefix.length>=magic.length&&magic.every((byte,index)=>prefix[index]===byte))return 'encrypted';
  // ZIP, gzip, 7z and RAR signatures are never extracted in this preview.
  const any=(signature:number[]):boolean=>prefix.length>=signature.length&&signature.every((byte,index)=>prefix[index]===byte);
  if(any([0x50,0x4b,3,4])||any([0x50,0x4b,5,6])||any([0x50,0x4b,7,8])||any([0x1f,0x8b])||
      any([0x37,0x7a,0xbc,0xaf,0x27,0x1c])||any([0x52,0x61,0x72,0x21,0x1a,7]))return 'archive';
  return 'json';
}
function invalid():never{throw Error('invalid backup inventory');}
function object(value:unknown):RecordValue {
  if(!value||typeof value!=='object'||Array.isArray(value))return invalid();
  return value as RecordValue;
}
function array(value:unknown,max=MAX_RECORDS):unknown[]|null {
  if(value===undefined)return null;
  if(!Array.isArray(value)||value.length>max)return invalid();
  return value;
}
function id(value:unknown):string {
  if(typeof value!=='string'||!value.trim()||value.length>200)return invalid();
  return value;
}
function number(value:unknown):number {
  if(typeof value!=='number'||!Number.isSafeInteger(value)||value<0)return invalid();
  return value;
}
function unique(ids:Set<string>,value:unknown):string {
  const key=id(value);if(ids.has(key))return invalid();ids.add(key);return key;
}
function count(rows:unknown[]|null):number|null{return rows===null?null:rows.length;}

/** JSON.parse silently accepts duplicate keys. The bounded scanner checks nesting,
 * token count, normalized keys (including escaped aliases), and grammar first. */
function strictBackupJson(raw:string):unknown {
  let i=raw.charCodeAt(0)===0xfeff?1:0;const start=i;let nodes=0;
  function ws():void{while(i<raw.length&&/[ \r\n\t]/.test(raw[i]))i++;}
  function stringToken():string {
    if(raw[i]!=='"')return invalid();const begin=i++;
    while(i<raw.length){
      const code=raw.charCodeAt(i++);
      if(code===34)return raw.slice(begin,i);
      if(code<32)return invalid();
      if(code===92){if(i>=raw.length)return invalid();i++;}
    }
    return invalid();
  }
  function value(depth:number):void{
    ws();if(++nodes>MAX_VALUES||depth>MAX_DEPTH||i>=raw.length)return invalid();
    const c=raw[i];
    if(c==='{'){
      i++;ws();if(raw[i]==='}'){i++;return;}
      const keys=new Set<string>();
      while(i<raw.length){
        ws();const key:unknown=JSON.parse(stringToken());
        if(typeof key!=='string'||keys.has(key))return invalid();keys.add(key);
        ws();if(raw[i++]!==':')return invalid();value(depth+1);ws();
        if(raw[i]==='}'){i++;return;}if(raw[i++]!==',')return invalid();
      }
      return invalid();
    }
    if(c==='['){
      i++;ws();if(raw[i]===']'){i++;return;}
      while(i<raw.length){value(depth+1);ws();if(raw[i]===']'){i++;return;}if(raw[i++]!==',')return invalid();}
      return invalid();
    }
    if(c==='"'){stringToken();return;}
    for(const literal of ['true','false','null'])if(raw.startsWith(literal,i)){i+=literal.length;return;}
    const begin=i;while(i<raw.length&&/[0-9eE+.\-]/.test(raw[i]))i++;
    if(i===begin)return invalid();
  }
  value(0);ws();if(i!==raw.length)return invalid();
  return JSON.parse(raw.slice(start));
}

function emptyCounts():BackupInventoryCounts {
  return {conversations:null,records:null,projects:null,providers:null,models:null,checkpoints:null,
    characters:null,assets:null,workspaceFiles:null,verifiedWorkspaceBytes:null};
}
function pang(doc:RecordValue,schema:number):BackupInventoryCounts{
  number(doc.exportedAt);const result=emptyCounts();
  const conversations=array(doc.conversations,1000),messages=array(doc.messages),groups=array(doc.conversationGroups,1000);
  const ids=new Set<string>(),messageIds=new Set<string>(),groupIds=new Set<string>(),orders=new Set<string>();
  if(groups!==null)for(const row of groups){const g=object(row);unique(groupIds,g.id);if(typeof g.name!=='string')return invalid();}
  if(conversations!==null)for(const row of conversations){
    const c=object(row);unique(ids,c.id);if(typeof c.title!=='string')return invalid();
    if(schema>=6&&c.group_id!==undefined&&c.group_id!==null&&!groupIds.has(id(c.group_id)))return invalid();
  }
  if(messages!==null)for(const row of messages){
    const m=object(row);unique(messageIds,m.id);const owner=id(m.conversationId),order=number(m.sortIndex);
    const key=JSON.stringify([owner,order]);if(!ids.has(owner)||orders.has(key)||typeof m.type!=='string'||typeof m.content!=='string')return invalid();orders.add(key);
  }
  result.conversations=count(conversations);result.records=count(messages);result.projects=count(groups);
  const providers=array(doc.providers,1000),providerIds=new Set<string>(),modelIds=new Set<string>();
  let modelCount=0,modelsKnown=providers!==null;
  if(providers!==null)for(const value of providers){
    const p=object(value),owner=unique(providerIds,object(p.provider).id),models=array(p.models,1000);
    if(models===null){modelsKnown=false;continue;}
    for(const row of models){const m=object(row);unique(modelIds,m.id);if(id(m.providerId)!==owner)return invalid();if(++modelCount>MAX_RECORDS)return invalid();}
  }
  result.providers=count(providers);result.models=modelsKnown?modelCount:null;
  const checkpoints=array(doc.contextCheckpoints,1000),checkpointIds=new Set<string>();
  if(checkpoints!==null)for(const row of checkpoints){const k=unique(checkpointIds,object(row).conversationId);if(!ids.has(k))return invalid();}
  result.checkpoints=count(checkpoints);
  if(doc.roleplay!==undefined&&doc.roleplay!==null){
    const roleplay=object(doc.roleplay),characters=array(roleplay.characters,1000),assets=array(roleplay.assets,1000);
    const characterIds=new Set<string>(),assetIds=new Set<string>();
    if(characters!==null)for(const row of characters)unique(characterIds,object(row).id);
    // Bound avatars can reference a character absent from the character catalog; do not
    // claim full Android cross-reference validation. Never decode avatar/image payloads.
    if(assets!==null)for(const row of assets)unique(assetIds,object(row).characterId);
    result.characters=count(characters);result.assets=count(assets);
  }
  return result;
}
function harmony(doc:RecordValue):BackupInventoryCounts {
  number(doc.createdAt);const result=emptyCounts(),chat=object(doc.conversations);
  if(chat.version!==1)return invalid();
  const conversations=array(chat.conversations,50);if(conversations===null)return invalid();
  const ids=new Set<string>();let records=0;
  const projects=array(chat.projects,50),projectIds=new Set<string>();
  if(projects!==null)for(const row of projects)unique(projectIds,object(row).id);
  for(const row of conversations){
    const c=object(row);unique(ids,c.id);if(typeof c.title!=='string')return invalid();
    if(c.projectId!==undefined&&!projectIds.has(id(c.projectId)))return invalid();
    const turns=array(c.turns,200),turnIds=new Set<string>();if(turns===null)return invalid();
    for(const item of turns){const t=object(item);unique(turnIds,t.id);if(typeof t.request!=='string'||typeof t.reply!=='string')return invalid();records++;}
  }
  if(typeof chat.selectedId!=='string'||(chat.selectedId&&!ids.has(chat.selectedId)))return invalid();
  result.conversations=conversations.length;result.records=records;result.projects=count(projects);
  const profiles=object(doc.profiles),providers=array(profiles.profiles,1000),providerIds=new Set<string>();
  if(providers===null)return invalid();
  let modelCount=0,modelsKnown=true;
  for(const row of providers){
    const provider=object(row);unique(providerIds,provider.id);const models=array(provider.models,1000);
    if(models===null){modelsKnown=false;continue;}
    const names=new Set<string>();for(const model of models){unique(names,model);if(++modelCount>MAX_RECORDS)return invalid();}
  }
  result.providers=providers.length;result.models=modelsKnown?modelCount:null;
  // Existing backup format stores workspace file bytes + CRC. Apply the existing flat-name,
  // per-file and total bounds but return only counts; no filenames or payload survive preview.
  const files=array(doc.files,100),names=new Set<string>();if(files===null)return invalid();
  let bytes=0;
  for(const item of files){
    const f=object(item),name=safeWorkspaceName(f.name);if(names.has(name)||typeof f.base64!=='string')return invalid();names.add(name);
    const decoded=decodeBase64(f.base64);
    if(decoded.length>4_000_000||crc32(decoded)!==number(f.crc32))return invalid();
    bytes+=decoded.length;if(bytes>32_000_000)return invalid();
  }
  result.workspaceFiles=files.length;result.verifiedWorkspaceBytes=bytes;
  return result;
}

/** A limited category inventory, not proof of restore compatibility or integrity.
 * No input fields, credential values, identifiers, paths, or titles in the returned result. */
export function inspectBackupJson(raw:string):BackupInventoryResult {
  if(typeof raw!=='string'||raw.length===0)return {status:'invalid'};
  if(raw.length>BACKUP_PREVIEW_MAX_BYTES)return {status:'too-large'};
  try{
    const doc=object(strictBackupJson(raw));
    if(doc.format==='eta-backup'){
      if(typeof doc.schemaVersion!=='number'||!Number.isSafeInteger(doc.schemaVersion)||doc.schemaVersion<1||doc.schemaVersion>6)return {status:'unsupported'};
      return {status:'metadata',source:'pang',schema:doc.schemaVersion,counts:pang(doc,doc.schemaVersion)};
    }
    if(doc.format==='harmony-agent-backup'){
      if(doc.version!==1)return {status:'unsupported'};
      return {status:'metadata',source:'harmony',schema:1,counts:harmony(doc)};
    }
    return {status:'unsupported'};
  }catch(_){return {status:'invalid'};} // never surface filenames, JSON fragments or secret values
}
