// Port of data/importer/ExternalChatReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { visitZipMembers } from '../eta/skills/skillZip';
import { exceedsLocalJsonByteLimit,parseBoundedLocalJson } from './boundedLocalJson';
import { ImportTextPreview,ImportTextConversation,previewSelectedConversationJson } from './conversationPreview';
import { ImportLimits,planLocalTextImport } from './localConversationImport';

export const CHAT_ARCHIVE_BYTES=64*1024*1024;
export interface ExternalChatCodec {
  decode:(data:Uint8Array)=>string;
  inflateRaw:(data:Uint8Array,size:number)=>Promise<Uint8Array>;
}

/** Consume only Android conversation export members, including numbered shards.
 * Never extract an entry or follow a reference inside a chat. The ZIP reader checks
 * names, size, offsets and CRC for every member, even when it isn't a conversation. */
export async function externalChatJson(input:Uint8Array,codec:ExternalChatCodec,current:()=>boolean):Promise<string>{
  const records:string[]=[];
  let textBytes=0,count=0;
  try{
    await visitZipMembers(input,bytes=>codec.decode(bytes),(bytes,size)=>codec.inflateRaw(bytes,size),
      {maxArchiveBytes:CHAT_ARCHIVE_BYTES,maxEntries:20000,maxPathDepth:96,maxSingleFileBytes:CHAT_ARCHIVE_BYTES,
        maxExtractedBytes:128*1024*1024,maxSkillFileBytes:0},()=>!current(),async()=>{},async(path,directory,data)=>{
        if(path.length>1024||path.includes(':'))throw Error('Path');
        if(directory||!/(^|\/)conversations(?:[-_][0-9]+)?\.json$/.test(path))return;
        textBytes+=data.length;
        if(textBytes>8000000)throw Error('Limit');
        const items=parseBoundedLocalJson(codec.decode(data),1000000);
        if(!Array.isArray(items)||items.length>1000-count)throw Error('Format');
        count+=items.length;
        for(const item of items)records.push(JSON.stringify(item));
      });
    if(!count||!current())throw Error('No conversations');
    return '['+records.join(',')+']';
  }catch(_){throw Error('无法读取所选会话压缩包');}
}

function chatTime(value:unknown,source:'chatgpt'|'claude'):number|undefined{
  if(typeof value!=='number'&&typeof value!=='string')return undefined;
  if(typeof value==='string'&&!value.trim())return undefined;
  if(source==='claude'&&(typeof value!=='string'||!/T.*(?:Z|[+-]\d\d:\d\d)$/i.test(value)))return undefined;
  const ms=source==='chatgpt'?Math.floor(Number(value)*1000):Date.parse(String(value));
  return Number.isSafeInteger(ms)&&ms>=0&&ms<=253402300799999?ms:undefined;
}

/** As in ExternalChatReader, a broken conversation cannot hide the other valid
 * exports. Validate the complete JSON syntax first and apply the existing strict
 * import planner to each record. Never truncate a record to fit a page. */
export function externalChatPages(raw:string,source:'chatgpt'|'claude',limits:ImportLimits):ImportTextPreview[]{
  if(exceedsLocalJsonByteLimit(raw,8000000))throw Error('Export too large');
  const input=parseBoundedLocalJson(raw,1000000);
  if(!Array.isArray(input)||!input.length||input.length>1000||limits.conversations<1)throw Error('Invalid export');
  const seen=new Set<string>(),records:ImportTextConversation[]=[];
  let omitted=0,messages=0;
  for(const item of input){
    if(!item||typeof item!=='object'||Array.isArray(item)){omitted++;continue;}
    const record=item as Record<string,unknown>;
    const id=source==='chatgpt'?record.id??record.conversation_id:record.uuid;
    if(typeof id!=='string'||!id.trim()||seen.has(id)){omitted++;continue;}
    let preview:ImportTextPreview;
    const name=source==='chatgpt'?record.title:record.name;
    if(typeof name==='string'&&name.length>1024){omitted++;continue;}
    try{
      preview=previewSelectedConversationJson(JSON.stringify([record]),source);
      const c=preview.conversations[0];
      if(!c){omitted++;continue;}
      const title=(typeof name==='string'&&name.trim()?name:c.messages[0].text).trim().split(/[\r\n]/)[0]
        .trim().slice(0,80).replace(/[\ud800-\udbff]$/,'');
      const enriched:ImportTextConversation={...c,title,
        createdAt:chatTime(source==='chatgpt'?record.create_time:record.created_at,source),
        updatedAt:chatTime(source==='chatgpt'?record.update_time:record.updated_at,source)};
      preview={...preview,conversations:[enriched]};
      planLocalTextImport(preview,limits);
    }catch(_){omitted++;continue;}
    seen.add(id);
    messages+=preview.counts.messages;
    if(messages>20000)throw Error('Message limit');
    omitted+=preview.counts.omitted;
    records.push(Object.freeze({...preview.conversations[0],candidateId:'preview-'+String(records.length+1)}));
  }
  if(!records.length)throw Error('No readable conversations');
  const pages:ImportTextPreview[]=[];
  const size=Math.min(50,limits.conversations);
  for(let i=0;i<records.length;i+=size){
    const conversations=records.slice(i,i+size);
    pages.push(Object.freeze({source,conversations:Object.freeze(conversations),
      counts:Object.freeze({conversations:conversations.length,messages:conversations.reduce((n,c)=>n+c.messages.length,0),omitted}),
      limitations:Object.freeze(['只导入已选文字会话。'])}));
  }
  return pages;
}
