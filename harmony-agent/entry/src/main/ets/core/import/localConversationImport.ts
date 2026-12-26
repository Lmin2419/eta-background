import { ImportTextPreview } from './conversationPreview';

export interface ImportLimits { conversations: number; turns: number; request: number; reply: number }
export interface LocalTextTurn { request: string; reply: string; missingReply: boolean }
export interface LocalTextConversation { title: string; turns: LocalTextTurn[] }
export function planLocalTextImport(preview: ImportTextPreview, limits: ImportLimits): LocalTextConversation[] {
  if (!['chatgpt','claude','pang'].includes(preview.source) || !Array.isArray(preview.conversations) ||
      !preview.conversations.length || preview.conversations.length>limits.conversations)
    throw new Error('没有可导入的文字会话，或超过本地会话数量限制；没有修改历史。');
  const result: LocalTextConversation[]=[];
  for (const c of preview.conversations) {
    if (typeof c.title!=='string'||!c.title.trim()||c.title.length>80||!Array.isArray(c.messages)||!c.messages.length)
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
    result.push({title:c.title,turns});
  }
  return result;
}
