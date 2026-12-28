// PANG adapter for ui/app/AgentConversationStore.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatTurn } from '../../conversations';
import type { SqlRow, SqlValue } from './sqlConversationDatabase';
import { AgentConversationStore, MESSAGE_PAGE_SIZE } from './agentConversationStore';
import { REFERENCE_PREFIX } from './chunkedText';

type BodyField = 'request' | 'reply' | 'reasoning';
type Query = (sql:string,args:SqlValue[])=>SqlRow[];
interface Page { conversation:string; index:number; ids:string[] }
interface Cell { stored:string; resolved?:string }
interface Body { field:BodyField; read:()=>string }
interface IndexedTurn { metadata:ChatTurn; fields:Body[]; replyPreview?:()=>string }
const indexed=new WeakMap<ChatTurn,IndexedTurn>();

// The repository keeps the turn identities, journal, flags and request previews.
// Keep the same enumerable document shape for backup, editing and context, but
// copying a view or inspecting an ID must not implicitly resolve a body.
function bind(turn:ChatTurn,body:Body,remember=false):void {
  // The controller already retains all presented rows until it releases the
  // earlier window. Reusing those strings avoids cache churn on every token.
  const read=remember?function(this:ChatTurn):string{
    const value=body.read();
    Object.defineProperty(this,body.field,{enumerable:true,configurable:true,writable:true,value});
    return value;
  }:body.read;
  Object.defineProperty(turn,body.field,{enumerable:true,configurable:true,get:read,
    set(this:ChatTurn,value:string){
      Object.defineProperty(this,body.field,{enumerable:true,configurable:true,writable:true,value});
    }});
}
export function copyTurnView(turn:ChatTurn,copy:(source:ChatTurn)=>ChatTurn,mode:'view'|'owner'|'presented'):ChatTurn {
  const entry=indexed.get(turn);
  if(!entry)return copy(turn);
  const result=copy(entry.metadata);
  if(mode==='owner')indexed.set(result,{metadata:{...result},fields:entry.fields,replyPreview:entry.replyPreview});
  for(const field of entry.fields)bind(result,field,mode==='presented');
  return result;
}
export function requestPreview(turn:ChatTurn|undefined):string {
  if(!turn)return '';
  const entry=indexed.get(turn);
  if(!turn.deletedUser)return (entry?.metadata??turn).request.slice(0,100);
  if(entry?.replyPreview)return entry.replyPreview();
  // Match SQLite substr's code-point semantics without copying an arbitrarily
  // long answer or splitting a surrogate pair at the preview boundary.
  let preview='',count=0;
  for(const rune of turn.reply){if(count++===100)break;preview+=rune;}
  return preview;
}

/** One cache per open database snapshot. Per-conversation page keys contain
 * the exact immutable message IDs, never offsets that a later edit could reuse.
 * A truncated sibling can disappear while retained earlier turns stay readable. */
export class RuntimeMessagePages {
  private page?:Page;
  private cache=new Map<Page,Map<string,Cell>>();
  constructor(private query:Query){}

  add(turn:ChatTurn,field:BodyField,conversation:string,sortIndex:number,id:string):void{
    let entry=indexed.get(turn);
    if(!entry){
      entry={metadata:{...turn},fields:[]};
      indexed.set(turn,entry);
    }
    if(field==='reply'&&turn.deletedUser){
      // For the last unpaired answer only. Avoid reading all of its chunks
      // merely to show the drawer, and leave ordinary cold startup untouched.
      let cached:string|undefined;
      entry.replyPreview=():string=>{
        if(cached!==undefined)return cached;
        const rows=this.query(
          "SELECT CASE WHEN substr(content,1,?)=? THEN (SELECT substr(k.content,1,100) FROM agent_text_chunks k "+
          "WHERE k.ownerTable='conversation_messages' AND k.ownerId=m.id AND k.field='content' AND k.chunkIndex=0) "+
          "ELSE substr(content,1,100) END AS preview FROM conversation_messages m WHERE id=? AND type='assistant'",
          [REFERENCE_PREFIX.length,REFERENCE_PREFIX,id]);
        if(rows.length!==1||typeof rows[0].preview!=='string')throw Error('会话消息已更新，请重新打开');
        cached=rows[0].preview;
        return cached;
      };
    }
    const index=Math.floor(sortIndex/MESSAGE_PAGE_SIZE);
    if(this.page?.conversation!==conversation||this.page.index!==index)this.page={conversation,index,ids:[]};
    const page=this.page;
    page.ids.push(id);
    const body:Body={field,read:()=>this.read(page,id)};
    entry.fields.push(body);
    bind(turn,body);
  }
  private read(page:Page,id:string):string{
    let contents=this.cache.get(page);
    if(contents)this.cache.delete(page);
    else{
      const rows=this.query('SELECT id,content FROM conversation_messages WHERE id IN ('+page.ids.map(()=>'?').join(',')+')',page.ids);
      contents=new Map(rows.map(row=>[String(row.id),{stored:String(row.content)}]));
    }
    this.cache.set(page,contents);
    if(AgentConversationStore.shouldReleaseEarlierMessages(this.cache.size*MESSAGE_PAGE_SIZE)){
      const oldest=this.cache.keys().next().value;
      if(oldest)this.cache.delete(oldest);
    }
    const cell=contents.get(id);
    if(!cell)throw Error('会话消息已更新，请重新打开');
    if(cell.resolved!==undefined)return cell.resolved;
    const text=cell.stored;
    if(!text.startsWith(REFERENCE_PREFIX))return text;
    const match=/^@eta:chunks:v1:(\d+):(\d+)$/.exec(text);
    if(!match||!Number.isSafeInteger(Number(match[1]))||!Number.isSafeInteger(Number(match[2]))||!Number(match[1])||!Number(match[2]))
      throw Error('会话正文索引无效');
    const count=Number(match[1]),parts:string[]=[];
    for(let offset=0;offset<count;offset+=MESSAGE_PAGE_SIZE){
      const rows=this.query("SELECT chunkIndex,content FROM agent_text_chunks WHERE ownerTable='conversation_messages' AND ownerId=? AND field='content' AND chunkIndex>=? ORDER BY chunkIndex LIMIT ?",[id,offset,Math.min(MESSAGE_PAGE_SIZE,count-offset)]);
      if(rows.length!==Math.min(MESSAGE_PAGE_SIZE,count-offset))throw Error('会话正文不完整');
      for(const row of rows){
        if(row.chunkIndex!==parts.length||typeof row.content!=='string')throw Error('会话正文顺序无效');
        parts.push(row.content);
      }
    }
    const value=parts.join('');
    if(value.length!==Number(match[2]))throw Error('会话正文长度无效');
    cell.resolved=value;
    return value;
  }
}
