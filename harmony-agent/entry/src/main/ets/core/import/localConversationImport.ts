import { ImportTextPreview } from './conversationPreview';

export interface ImportLimits { title?:number; conversations: number; turns: number; request: number; reply: number }
export interface LocalTextTurn { request: string; reply: string; missingReply: boolean }
export interface LocalTextConversation { externalId?:string; createdAt?:number; updatedAt?:number; title: string; turns: LocalTextTurn[] }
export function planLocalTextImport(preview: ImportTextPreview, limits: ImportLimits): LocalTextConversation[] {
  if (!['chatgpt','claude','pang'].includes(preview.source) || !Array.isArray(preview.conversations) ||
      !preview.conversations.length || preview.conversations.length>limits.conversations)
    throw new Error('没有可导入的文字会话，或超过本地会话数量限制；没有修改历史。');
  const result: LocalTextConversation[]=[];
  for (const c of preview.conversations) {
    if (typeof c.title!=='string'||!c.title.trim()||c.title.length>(limits.title??80)||!Array.isArray(c.messages)||!c.messages.length)
      throw new Error('会话名称或消息不符合本地格式；没有修改历史。');
    const turns: LocalTextTurn[]=[];
    let pending: string|undefined;
    let previous=-1;
    for (const message of c.messages) {
      if (!Number.isSafeInteger(message.sourceOrder)||message.sourceOrder<=previous||typeof message.text!=='string'||!message.text.trim())
        throw new Error('消息顺序或内容无效；没有修改历史。');
      previous=message.sourceOrder;
      if (message.role==='user') {
        if (pending!==undefined||message.text.length>limits.request)
          throw new Error('只能导入按顺序交替、且单条长度符合本地限制的文字消息；没有截断或修改历史。');
        pending=message.text;
      } else if (message.role==='assistant') {
        if (pending===undefined||message.text.length>limits.reply)
          throw new Error('只能导入按顺序交替、且单条长度符合本地限制的文字消息；没有截断或修改历史。');
        turns.push({request:pending,reply:message.text,missingReply:false});pending=undefined;
      } else {
        throw new Error('不支持的消息角色；没有修改历史。');
      }
      if(turns.length>limits.turns)throw new Error('单个会话轮次超过本地限制；没有修改历史。');
    }
    if(pending!==undefined)turns.push({request:pending,reply:'',missingReply:true});
    if(turns.length>limits.turns) throw new Error('单个会话轮次超过本地限制；没有修改历史。');
    const row:LocalTextConversation={title:c.title,turns};
    if(preview.source!=='pang'){
      // Only accept an identity produced by ExternalChatImporter. Never reuse
      // a file-supplied identifier as a local conversation ID.
      if(c.externalId!==undefined){
        if(!/^import-[a-f0-9]{8}-[a-f0-9]{4}-3[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(c.externalId))
          throw Error('Invalid external identity');
        row.externalId=c.externalId;
      }
      if(c.createdAt!==undefined&&Number.isSafeInteger(c.createdAt)&&c.createdAt>=0)row.createdAt=c.createdAt;
      if(c.updatedAt!==undefined&&Number.isSafeInteger(c.updatedAt)&&c.updatedAt>=0)row.updatedAt=c.updatedAt;
    }
    result.push(row);
  }
  return result;
}

// The original import sheet defaults to all conversations selected. Narrow
// the already validated text-only document without allowing an invalid or
// over-limit batch to become eligible through selection.
export function selectLocalTextImport(preview: ImportTextPreview, candidateIds: readonly string[], limits: ImportLimits): ImportTextPreview {
  planLocalTextImport(preview,limits);
  const available=new Set<string>();
  for(const conversation of preview.conversations){
    if(!conversation.candidateId||available.has(conversation.candidateId))throw new Error('会话选择无效；没有修改历史。');
    available.add(conversation.candidateId);
  }
  const chosen=new Set(candidateIds);
  if(!chosen.size||chosen.size!==candidateIds.length)throw new Error('会话选择无效；没有修改历史。');
  const conversations=preview.conversations.filter(c=>chosen.has(c.candidateId));
  if(conversations.length!==chosen.size)throw new Error('会话选择无效；没有修改历史。');
  const selected:ImportTextPreview={source:preview.source,conversations,
    counts:{conversations:conversations.length,messages:conversations.reduce((n,c)=>n+c.messages.length,0),omitted:preview.counts.omitted},
    limitations:preview.limitations};
  planLocalTextImport(selected,limits);
  return selected;
}

/** Pagination only bounds the number of cards ArkUI draws at once.
 * Selection and the single confirmed commit always span the whole file. */
export function textPreviewPages(preview:ImportTextPreview,pageSize=50):ImportTextPreview[]{
  if(!Number.isSafeInteger(pageSize)||pageSize<1||!preview.conversations.length)throw Error('No readable conversations');
  const pages:ImportTextPreview[]=[];
  for(let i=0;i<preview.conversations.length;i+=pageSize){
    const conversations=preview.conversations.slice(i,i+pageSize);
    pages.push(Object.freeze({source:preview.source,unreadable:preview.unreadable,conversations:Object.freeze(conversations),
      counts:Object.freeze({conversations:conversations.length,messages:conversations.reduce((n,c)=>n+c.messages.length,0),
        omitted:preview.counts.omitted}),limitations:preview.limitations}));
  }
  return pages;
}

export function combineTextPages(pages:readonly ImportTextPreview[]):ImportTextPreview {
  const first=pages[0];
  if(!first||pages.some(p=>p.source!==first.source||!p.conversations.length))throw Error('Invalid preview');
  if(pages.length===1)return first;
  const conversations=pages.flatMap(page=>page.conversations);
  return Object.freeze({source:first.source,unreadable:first.unreadable,conversations:Object.freeze(conversations),
    counts:Object.freeze({conversations:conversations.length,messages:conversations.reduce((n,c)=>n+c.messages.length,0),
      omitted:first.counts.omitted}),limitations:first.limitations});
}
