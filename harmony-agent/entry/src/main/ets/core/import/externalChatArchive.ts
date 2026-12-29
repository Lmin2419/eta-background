// Port of data/importer/ExternalChatReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { sessionNameUuid } from '../eta/protocol/providerRequestHeaders';
import { visitZipMembers } from '../eta/skills/skillZip';
import { exceedsLocalJsonByteLimit } from './boundedLocalJson';
import { ImportTextPreview,ImportTextConversation,previewExternalChat } from './conversationPreview';
import { EXTERNAL_LIMITS, ExternalChatFrames } from './externalChatReader';
import { ImportLimits,planLocalTextImport,textPreviewPages } from './localConversationImport';

export type ExternalFormat='chatgpt'|'claude'|'auto';
export type ExternalProblem='unknown'|'limit'|'invalid'|'unreadable';
export function externalProblem(error:unknown):ExternalProblem{
  const reason=error instanceof Error?error.message:'';
  if(reason==='Unknown external format'||reason==='No conversations')return 'unknown';
  if(reason==='Limit'||reason==='Export too large')return 'limit';
  if(reason==='Invalid external chat file'||reason==='Invalid local JSON preview'||reason==='无法读取所选会话压缩包'||reason==='No readable conversations')return 'invalid';
  return 'unreadable';
}
export const CHAT_ARCHIVE_BYTES=EXTERNAL_LIMITS.bytes;
export interface ExternalChatCodec {
  decode:(data:Uint8Array)=>string;
  decodeMember?:(data:Uint8Array,consume:(part:string)=>void)=>void;
  inflateRaw:(data:Uint8Array,size:number)=>Promise<Uint8Array>;
}

/** Never extract an entry or follow a reference inside a chat. All inflated
 * bytes, even ignored ZIP members, count against Android's shared budget. */
async function visitExports(input:Uint8Array,codec:ExternalChatCodec,current:()=>boolean,
    emit:(item:unknown)=>void):Promise<void>{
  let count=0;
  try{
    await visitZipMembers(input,bytes=>codec.decode(bytes),(bytes,size)=>codec.inflateRaw(bytes,size),
      {maxArchiveBytes:CHAT_ARCHIVE_BYTES,maxEntries:EXTERNAL_LIMITS.entries,maxPathDepth:1024,
        maxSingleFileBytes:CHAT_ARCHIVE_BYTES,maxExtractedBytes:CHAT_ARCHIVE_BYTES,maxSkillFileBytes:0},
      ()=>!current(),async()=>{},async(path,directory,data)=>{
        if(path.length>1024||path.includes(':'))throw Error('Path');
        if(directory||!/(^|\/)conversations(?:[-_][0-9]+)?\.json$/.test(path))return;
        const reader=new ExternalChatFrames(value=>{
          if(++count>EXTERNAL_LIMITS.chats||!current())throw Error('Limit');
          emit(value);
        });
        if(codec.decodeMember)codec.decodeMember(data,part=>reader.feed(part));
        else reader.feed(codec.decode(data));
        reader.finish();
      });
    if(!count||!current())throw Error('No conversations');
  }catch(error){
    if(error instanceof Error&&(error.message==='Limit'||error.message==='Export too large'||error.message==='No conversations'))throw error;
    throw Error('无法读取所选会话压缩包');
  }
}

/** Text adapter for callers that need a serialized list. The native picker
 * sends each item straight to ExternalChatSelection without a second JSON copy. */
export async function externalChatJson(input:Uint8Array,codec:ExternalChatCodec,current:()=>boolean):Promise<string>{
  const records:string[]=[];
  await visitExports(input,codec,current,item=>{if(item!==null)records.push(JSON.stringify(item));});
  if(!records.length)throw Error('无法读取所选会话压缩包');
  return '['+records.join(',')+']';
}

function chatTime(value:unknown,source:'chatgpt'|'claude'):number|undefined{
  if(typeof value!=='number'&&typeof value!=='string')return undefined;
  if(typeof value==='string'&&!value.trim())return undefined;
  if(source==='claude'&&(typeof value!=='string'||!/T.*(?:Z|[+-]\d\d:\d\d)$/i.test(value)))return undefined;
  const ms=source==='chatgpt'?Math.floor(Number(value)*1000):Date.parse(String(value));
  return Number.isSafeInteger(ms)&&ms>=0&&ms<=253402300799999?ms:undefined;
}

export class ExternalChatSelection {
  private seen=new Set<string>();
  private records:ImportTextConversation[]=[];
  private omitted=0;
  private count=0;
  private unreadable=0;
  private firstProblem='';
  private skip(reason:string):void{
    this.unreadable++;this.omitted++;
    if(!this.firstProblem)this.firstProblem=reason;
  }
  constructor(private source:ExternalFormat,private limits:ImportLimits){}

  framer():ExternalChatFrames{return new ExternalChatFrames(item=>this.add(item));}

  add(item:unknown):void{
    if(++this.count>EXTERNAL_LIMITS.chats)throw Error('Export too large');
    if(!item||typeof item!=='object'||Array.isArray(item)){this.skip(item===null?'Limit':'Invalid external chat file');return;}
    const record=item as Record<string,unknown>;
    const gpt=!!record.mapping&&typeof record.mapping==='object'&&!Array.isArray(record.mapping);
    const claude=Array.isArray(record.chat_messages);
    if(gpt===claude){this.skip('Unknown external format');return;}
    const source=this.source==='auto'?(gpt?'chatgpt':'claude'):this.source;
    const id=source==='chatgpt'?record.id??record.conversation_id:record.uuid;
    if(typeof id!=='string'||!id.trim()){this.skip('Invalid external chat file');return;}
    if(id.length>EXTERNAL_LIMITS.id){this.skip('Limit');return;}
    const identity=source.toUpperCase()+':'+id;
    if(this.seen.has(identity)){this.omitted++;return;}
    const name=source==='chatgpt'?record.title:record.name;
    try{
      const parsed=previewExternalChat(record,source),conversation=parsed.conversations[0];
      if(!conversation){this.skip('Invalid external chat file');return;}
      // ExternalChatImporter.title uses the first non-blank line, up to 60 characters.
      const title=(typeof name==='string'&&name.trim()?name:conversation.messages[0].text).trim().split(/[\r\n]/)[0]
        .trim().slice(0,60).replace(/[\ud800-\udbff]$/,'');
      const enriched:ImportTextConversation={...conversation,title,
        externalId:'import-'+sessionNameUuid(identity),externalSource:source,
        createdAt:chatTime(source==='chatgpt'?record.create_time:record.created_at,source),
        updatedAt:chatTime(source==='chatgpt'?record.update_time:record.updated_at,source)};
      planLocalTextImport({...parsed,conversations:[enriched]},this.limits);
      this.seen.add(identity);
      this.omitted+=parsed.counts.omitted;
      this.records.push(Object.freeze({...enriched,candidateId:'preview-'+String(this.records.length+1)}));
    }catch(_){this.skip('Invalid external chat file');}
  }

  pages():ImportTextPreview[]{
    if(!this.records.length)throw Error(this.firstProblem||'Unknown external format');
    const source=this.source==='auto'?this.records[0].externalSource!:this.source;
    const counts={conversations:this.records.length,messages:this.records.reduce((n,c)=>n+c.messages.length,0),omitted:this.omitted};
    return textPreviewPages({source,unreadable:this.unreadable,conversations:this.records,counts,limitations:Object.freeze(['只导入已选文字会话。'])},
      Math.min(50,this.limits.conversations));
  }
}

export async function externalArchivePages(input:Uint8Array,codec:ExternalChatCodec,current:()=>boolean,
    source:ExternalFormat,limits:ImportLimits):Promise<ImportTextPreview[]>{
  const selection=new ExternalChatSelection(source,limits);
  await visitExports(input,codec,current,item=>selection.add(item));
  return selection.pages();
}

export function externalChatPages(raw:string,source:ExternalFormat,limits:ImportLimits):ImportTextPreview[]{
  if(exceedsLocalJsonByteLimit(raw,EXTERNAL_LIMITS.bytes))throw Error('Export too large');
  const selection=new ExternalChatSelection(source,limits);
  const reader=selection.framer();
  reader.feed(raw);reader.finish();
  return selection.pages();
}
