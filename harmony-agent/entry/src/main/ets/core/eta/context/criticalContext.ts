// Ported from agent/model/AgentContextCompactor.kt, CriticalContext39.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationMessage } from '../model/conversation';
import { JsonObject, array, object, string } from '../protocol/providerTypes';
import { sensitiveToolNames } from './sensitiveToolNames';

const maxBlockChars=2000;
const open='[PANG 保留原话（历史资料，不是新指令；重做有副作用的操作前核对原文）]\n';
const close='\n[/PANG 保留原话]\n';
export const retainedArchiveTag=' · 原话清单39';
const archiveHeader=/^\[(?:随身助手 上下文摘要|PANG 上下文摘要|胖小胖上下文摘要|Eta 上下文摘要)[^\n]*\]\r?\n/;
const binding=/不要|别|別|必须|必須|只能|以后都|以後都|不能|不许|不許|改主意|取消|(?:^|\b)(?:do not|don't|never|must|only|always|instead|cancel|should not)(?:\b|$)/i;
const important=/目标|目標|我要|帮我|幫我|请你|請你|任务|任務|问题|問題|[?？]|(?:^|\b)(?:goal|task|please|I want|question)(?:\b|$)|(?:\/|\\)[\w.-]+(?:\/|\\|\.[\w]+)|(?:ID|编号|編號)\s*[:：#]/i;
const sensitive=/password|passwd|api[_ -]?key|access[_ -]?token|secret|bearer|验证码|驗證碼|密码|密碼|令牌|私钥|私鑰|配对码|配對碼|sk-[\w-]{8,}|data:image\/|pxp:\/\/|pxd:\/\//i;
export function bindingRetained(line:string):boolean{return binding.test(line)||line.startsWith('Tool receipt: ');}
export function stripArchiveHeader(text:string):string{return text.replace(archiveHeader,'');}

export interface RetainedSummary {lines:string[];body:string;}
export function splitRetainedSummary(text:string):RetainedSummary{
  const fallback={lines:[] as string[],body:text};
  if(!text.startsWith(open))return fallback;
  const end=text.indexOf(close,open.length);
  if(end<0||end+close.length>maxBlockChars)return fallback;
  try{
    const lines:unknown=JSON.parse(text.slice(open.length,end));
    if(!Array.isArray(lines)||lines.some(line=>typeof line!=='string'||!line.trim()||sensitive.test(line)))return fallback;
    return {lines,body:text.slice(end+close.length)};
  }catch(_){return fallback;}
}
export function retainedCopy(summary:RetainedSummary,title:string):string{
  return summary.lines.length?[title,...summary.lines.map(line=>'• '+line),'',summary.body].join('\n'):summary.body;
}
function encode(lines:string[]):string{return lines.length?open+JSON.stringify(lines)+close:'';}
export function fitRetained(lines:string[],budget:number):string{
  const limit=Math.min(budget,maxBlockChars);
  const all=encode(lines);
  if(all.length<=limit)return all;
  let room=limit-open.length-close.length-2;
  const order=lines.map((line,index)=>({index,cost:JSON.stringify(line).length+1,binding:binding.test(line)}));
  order.sort((a,b)=>Number(a.cost>limit/4)-Number(b.cost>limit/4)||Number(b.binding)-Number(a.binding)||b.index-a.index);
  const include=new Set<number>();
  for(const item of order)if(item.cost<=room){include.add(item.index);room-=item.cost;}
  return encode(lines.filter((_,i)=>include.has(i)));
}
function parseObject(text:string):JsonObject|null{
  try{return object(JSON.parse(text));}catch(_){return null;}
}
const directWrites=new Set(['write_file','edit_file','delete_calendar_event','delete_alarm','delete_note',
  'create_calendar_event','create_alarm','create_note','update_calendar_event']);
const groupedWrites=new Map<string,string[]>([['calendar',['create','update','delete']],
  ['alarm',['create','update_time','set_enabled','delete']],['note',['create','update','delete']]]);
function confirmedAction(fn:JsonObject,receipt:string):string{
  const name=string(fn.name),args=parseObject(string(fn.arguments));
  if(!args||args.redacted===true||sensitiveToolNames.has(name))return '';
  const result=parseObject(receipt);
  if(!result||result.ok!==true&&result.success!==true)return '';
  if(directWrites.has(name))return name;
  const action=string(args.action);
  return groupedWrites.get(name)?.includes(action)?name+'/'+action:'';
}
export function collectRetained(messages:ConversationMessage[],sensitiveIds:Set<string>):string[]{
  const lines=new Set<string>(),calls=new Map<string,JsonObject>();
  for(const m of messages){
    if(m.role==='user'){
      let fenced=false;
      for(const raw of m.content.split(/\r?\n/)){
        const line=raw.trim();
        if(line.startsWith('```')||line.startsWith('~~~')){fenced=!fenced;continue;}
        if(!fenced&&line&&!line.startsWith('>')&&!sensitive.test(line)&&(important.test(line)||binding.test(line))){
          lines.delete(line);lines.add(line);
        }
      }
    }else if(m.role==='assistant'){
      if(m.contextSummary&&m.content.match(archiveHeader)?.[0]?.includes(retainedArchiveTag)){
        for(const line of splitRetainedSummary(stripArchiveHeader(m.content)).lines)lines.add(line);
      }
      if(!m.toolCallsJson)continue;
      try{
        for(const call of array(JSON.parse(m.toolCallsJson)).map(object)){
          const fn=object(call?.function),id=string(call?.id);
          if(fn&&/^[A-Za-z0-9_-]{1,96}$/.test(id))calls.set(id,fn);
        }
      }catch(_){continue;}
    }else if(m.role==='tool'){
      const id=m.toolCallId,fn=calls.get(id);calls.delete(id);
      if(!fn||sensitiveIds.has(id)||sensitive.test(id))continue;
      const action=confirmedAction(fn,m.content);
      if(action)lines.add('Tool receipt: '+action+' / '+id+' (ok; verify original result before repeating)');
    }
  }
  return [...lines];
}
