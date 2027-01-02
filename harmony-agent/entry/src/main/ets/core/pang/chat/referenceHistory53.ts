// Ported from agent/tool/ConversationHistoryTool.kt, AgentConversationToolCatalog.kt and
// agent/runtime/AgentRuntimeRunExecutor.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Conversation } from '../../conversations';
import type { ChatTools } from '../../foundation/chatTools';
import { tool } from '../../model';
import { maskReferenceText } from './queuePreview';

export interface HistoryRepository {
  get(id:string):Conversation|undefined;
  readHistory?(id:string):Promise<Conversation|undefined>;
}
export interface HistoryRecord53 {role:string; content:string; toolName?:string}
export async function readReferenceHistory(repo:HistoryRepository,id:string):Promise<Conversation|undefined>{
  return repo.readHistory?repo.readHistory(id):repo.get(id);
}
export function historyRecords53(conversation:Conversation):HistoryRecord53[]{
  const history:HistoryRecord53[]=[];
  for(const turn of conversation.turns){
    if(turn.waitingNetwork||turn.rewriteTarget)continue;
    if(!turn.deletedUser)history.push({role:'user',content:maskReferenceText(turn.request)});
    for(const supplement of turn.supplements||[])history.push({role:'user',content:maskReferenceText(supplement.text)});
    // Never serialize raw tool input, credentials, images, reasoning or activity metadata.
    for(const step of turn.steps)history.push({role:'tool',toolName:step.tool,content:step.status});
    if(!turn.deletedAssistant&&turn.reply)history.push({role:'assistant',content:maskReferenceText(turn.reply)});
  }
  return history;
}
function pageInteger(value:object|string|number|undefined,fallback:number):number {
  if(value===undefined)return fallback;
  if(typeof value!=='number'||!Number.isSafeInteger(value)||value<0)throw Error('Invalid history cursor');
  return value;
}
interface HistoryEntry {
  role:string;message_index:number;offset:number;text:string;complete:boolean;total_chars:number;
  match_offset?:number;snippet?:boolean;
}
export function referenceHistoryTool(repo:HistoryRepository,self:string,selected:ReadonlySet<string>):ChatTools{
  const snapshots=new Map<string,HistoryRecord53[]>();
  const allowed=new Set(selected);
  let generation=0;
  return {definitions:[tool('conversation_history','检索或展开会话的完整脱敏历史。省略 conversation_id 读取当前会话，其他会话须在本轮显式引用。传 query 查命中片段，或按 message_index、offset 展开原文。沿 next_message_index、next_offset 继续，同一会话续读固定快照，从零开始可刷新。工具敏感原文、图片和思考签名不在其中。',{
    conversation_id:{type:'string',maxLength:128},query:{type:'string',maxLength:500},
    message_index:{type:'integer',minimum:0},offset:{type:'integer',minimum:0},
    max_chars:{type:'integer',minimum:256,maximum:8000}
  },[])],device:{
    invalidate(){generation++;snapshots.clear();},
    async execute(name,args,control){
      const expected=generation;
      control.check();
      const requested=typeof args.conversation_id==='string'?args.conversation_id.trim():'',id=requested||self;
      const missing=()=>({ok:false,code:'conversation_not_found',message:'未找到指定的历史会话，请确认会话 ID 是否正确或会话是否已被删除。',
        data:{ok:false,error:'conversation_not_found',conversation_id:id.slice(0,128)}});
      if(name!=='conversation_history'||(args.conversation_id!==undefined&&typeof args.conversation_id!=='string')||
        id.length>128||/[\x00-\x1f\x7f]/.test(id)||(id!==self&&!allowed.has(id))||!repo.get(id))return missing();
      let index=pageInteger(args.message_index as number|undefined,0),offset=pageInteger(args.offset as number|undefined,0);
      let remaining=pageInteger(args.max_chars as number|undefined,8000);
      const query=typeof args.query==='string'?args.query.toLowerCase():'';
      if(query.length>500||remaining<256||remaining>8000)throw Error('Invalid history query');
      let records=index||offset?snapshots.get(id):undefined;
      if(!records){
        const conversation=await readReferenceHistory(repo,id);
        control.check();
        if(!conversation||conversation.id!==id||!repo.get(id)||expected!==generation)return missing();
        records=historyRecords53(conversation);
        snapshots.set(id,records);
      }
      if(index>records.length)throw Error('Invalid history cursor');
      const entries:HistoryEntry[]=[];
      while(index<records.length&&remaining>0&&entries.length<20){
        const row=records[index],text=JSON.stringify(row);
        let start=offset,end=Math.min(text.length,start+remaining),match:number|undefined;
        if(query.trim()){
          if(entries.length&&remaining<128)break;
          match=text.toLowerCase().indexOf(query,offset);
          if(match<0){index++;offset=0;continue;}
          if(offset===0&&text.length<=remaining&&text.length<=1600){start=0;end=text.length;}
          else{
            const size=Math.min(remaining,1200);
            if(size<query.length&&entries.length)break;
            start=Math.max(offset,match-Math.floor(size/3));
            if(start>offset&&/[\udc00-\udfff]/.test(text[start]))start--;
            end=Math.min(text.length,start+size);
          }
        }else if(offset>text.length)throw Error('Invalid history cursor');
        if(end<text.length&&end>start&&/[\ud800-\udbff]/.test(text[end-1]))end--;
        if(end===start&&start<text.length)break;
        const entry:HistoryEntry={role:row.role,message_index:index,offset:start,text:text.slice(start,end),
          complete:end===text.length&&(!query.trim()||start===0),total_chars:text.length};
        if(match!==undefined){entry.match_offset=match;if(!entry.complete)entry.snippet=true;}
        entries.push(entry);remaining-=end-start;
        if(end<text.length){
          if(match===undefined){offset=end;break;}
          if(text.toLowerCase().indexOf(query,end)>=0){offset=end;continue;}
        }
        index++;offset=0;
      }
      return {ok:true,data:{ok:true,...(requested?{conversation_id:id}:{}),total_messages:records.length,
        entries,has_more:index<records.length,next_message_index:index,next_offset:offset}};
    }
  }};
}
