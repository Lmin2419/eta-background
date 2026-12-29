// Ported from DesktopSessionSheets.kt / DesktopToolPresentation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskFrame, list, num, object, seq, str } from './desktopControls';

export interface ChildSession {
  id:string;mode:string;title:string;name:string;running:boolean;completed:boolean;duration:number;tokens:number;
}
export function childSessions(data:DeskFrame):ChildSession[]{
  const children:ChildSession[]=[];
  for(const child of list(data.children)){
    const id=str(child.id),timing=object(child.timing);
    if(!id||children.some(item=>item.id===id))continue;
    children.push({id,mode:str(child.mode),name:str(child.name),title:str(child.label)||str(child.title)||str(child.name)||id,
      running:child.running===true,completed:timing.lastTurnCompleted===true,
      duration:num(timing.settledMs),tokens:num(object(child.usage).total)});
  }
  return children;
}

export function hiddenTrigger(kind:string):boolean{
  return ['todo-reminder','repeat-tool-reminder','tool-registry','ptc-mode','action-cards','timeline-priority',
    'compact-checkpoint','cua-activity','cua-held-inputs','cua-inputs-released','dsh-session-title-llm',
    'cordis-host-runner'].includes(kind);
}
export interface DisplayTool {id:string;kind:string;target:string;count?:number;done?:number}
function displayPath(path:string):string{return path.replace(/\\/g,'/').split('/').filter(Boolean).slice(-2).join('/')||path;}
function argumentsOf(block:DeskFrame):DeskFrame{
  if(block.summary&&typeof block.summary==='object')return object(block.summary);
  if(typeof block.args!=='string')return object(block.args);
  try{return object(JSON.parse(block.args));}catch(_){return {};}
}
export function describeTool(block:DeskFrame):DisplayTool{
  const name=str(block.name),id=str(block.id),fields=argumentsOf(block);
  const path=displayPath(str(fields.file_path)||str(fields.path)),pattern=str(fields.pattern);
  const title=(kind:string,target:string):DisplayTool=>({id,kind,target});
  if(name==='read'&&path)return title(name,path+(num(fields.offset)>1?' L'+num(fields.offset):''));
  if(name==='str_replace_editor'&&path)return title('edit',path);
  if(path&&['edit','write','present'].includes(name))return title(name,path);
  if(name==='apply_patch'){
    const files=list(fields.files).map(file=>str(file.path)).filter(Boolean);
    return {id,kind:'patch',target:files[0]?displayPath(files[0]):'',count:files.length};
  }
  if(pattern&&(name==='grep'||name==='glob'))return title(name,pattern);
  if(name==='web_fetch'&&str(fields.url)){
    const url=str(fields.url),host=/^https?:\/\/(?:[^\s/]+@)?(?:www\.)?([^/?#:]+)/i.exec(url);
    return title('fetch',host?.[1]||url);
  }
  if(name==='web_search'){
    const query=str(fields.query)||str(Array.isArray(fields.queries)?fields.queries[0]:undefined);
    if(query)return title('search',query);
  }
  if(name==='skill'&&(fields.name||fields.skill))return title(name,str(fields.name)||str(fields.skill));
  if(name==='todo_write'){
    const todos=list(fields.todos);
    return {id,kind:'todo',target:'',count:todos.length,done:todos.filter(todo=>todo.status==='completed').length};
  }
  if(name.startsWith('job_'))return title('job',str(fields.job_id)||str(fields.jobId)||str(fields.id));
  if(name.startsWith('schedule_'))return title('schedule',str(fields.title)||str(fields.name)||str(fields.schedule_id)||str(fields.id));
  if(name.startsWith('terminal_'))return title('terminal',str(fields.title)||str(fields.id));
  if(name==='workflow')return title('workflow',str(object(fields.meta).name)||str(fields.name)||name);
  return title('plain',str(fields.description)||path||pattern||str(fields.query)||str(fields.url)||name);
}

export interface TurnData {
  started:number;ended:number;steps:number;models:string[];hasUsage:boolean;
  input:number;read:number;write:number;output:number;reasoning:number;
  response:number;speed:number;tools:number;
}
export interface Trace {
  time:number;turn:number;step:number;first:number;model:string;call:string;
  input:number;read:number;write:number;output:number;reasoning:number;usage:boolean;
}
export function traceFrame(frame:DeskFrame):Trace{
  const profile=object(frame.model),usage=object(frame.usage);
  return {time:seq(frame.time),turn:num(frame.turn),step:num(frame.step),first:seq(frame.firstTokenAt),
    model:profile.provider&&profile.model?str(profile.provider)+' / '+str(profile.model):'',call:str(frame.callId),
    input:num(usage.input),read:num(usage.cacheRead),write:num(usage.cacheWrite),output:num(usage.output),
    reasoning:num(usage.reasoning),usage:!!frame.usage};
}
interface TurnTrace {seq:number;kind:string;trace?:Trace}
export function completedTurns(rows:TurnTrace[]):Map<number,TurnData>{
  const data=new Map<number,TurnData>();
  let starts=new Map<number,number>(),tools=new Map<string,number>(),active=-1;
  let response=0,samples=0,decoded=0,elapsed=0;
  let turn:TurnData|undefined;
  // A page may start in the middle of a turn. Never invent a missing duration.
  for(const row of rows){
    const t=row.trace;if(!t)continue;
    if(!turn||row.kind==='turn_start'||(row.kind==='assistant'&&t.turn!==active)){
      starts.clear();tools.clear();response=0;samples=0;decoded=0;elapsed=0;active=t.turn;
      turn={started:row.kind==='turn_start'?t.time:-1,ended:-1,steps:0,models:[],hasUsage:false,
        input:0,read:0,write:0,output:0,reasoning:0,response:0,speed:0,tools:0};
    }
    if(row.kind==='step_start'&&t.time>=0)starts.set(t.step,t.time);
    if(row.kind==='tool_call'&&t.call&&t.time>=0)tools.set(t.call,t.time);
    if(row.kind==='tool_result'&&t.call){
      const start=tools.get(t.call);tools.delete(t.call);
      if(start!==undefined)turn.tools+=Math.max(0,t.time-start);
    }
    if(row.kind==='assistant'){
      turn.steps++;
      if(t.model&&!turn.models.includes(t.model))turn.models.push(t.model);
      if(t.usage)turn.hasUsage=true;
      turn.input+=t.input;turn.read+=t.read;turn.write+=t.write;turn.output+=t.output;turn.reasoning+=t.reasoning;
      if(t.first>=0){
        const start=starts.get(t.step);
        if(start!==undefined){response+=Math.max(0,t.first-start);samples++;}
        if(t.output>0&&t.time>t.first){elapsed+=t.time-t.first;decoded+=t.output;}
      }
    }
    if(row.kind==='turn_end'){
      turn.ended=t.time;turn.response=samples?Math.round(response/samples):0;
      turn.speed=elapsed?Math.round(decoded*10000/elapsed)/10:0;
      if(turn.steps&&t.turn===active)data.set(row.seq,turn);
      turn=undefined;
    }
  }
  return data;
}

import { AgentChatMessageUi } from '../../eta/model/conversation';
import { ConversationMarkdownExporter, ExportLabels } from '../../eta/conversationMarkdownExporter';

export interface TranscriptLine {
  seq:number;kind:string;text:string;detail:string;images:string[];tool:string;failed:boolean;metadata:string;
}
export function sessionMarkdown(title:string,rows:TranscriptLine[],labels:ExportLabels):string{
  const messages:AgentChatMessageUi[]=[];
  for(const row of rows){
    const id=String(row.seq);
    if(row.kind==='user'){
      messages.push({id,kind:'user',content:row.text,images:row.images,isEdited:false});
      continue;
    }
    if(row.kind==='assistant'&&!row.tool&&row.detail){
      messages.push({id:'think-'+id,kind:'thinking',content:row.detail,isStreaming:false,elapsedSeconds:null,collapsed:true});
    }
    if(row.text){
      messages.push({id,kind:'assistant',content:row.text,isStreaming:false,renderMarkdown:true,
        usage:null,characterEditable:false,candidateCount:1,selectedCandidate:0,searchSuggestionsHtml:[]});
    }
    if(row.tool||row.kind==='tool_result'){
      messages.push({id:'tool-'+id,kind:'tool',toolName:row.tool||'tool_result',
        status:row.kind==='tool_result'?(row.failed?'Failed':'Success'):'Unknown',argumentsSummary:row.tool?row.detail:'',
        command:null,resultSummary:row.tool?null:[row.detail,row.metadata].filter(Boolean).join('\n'),imageCount:row.images.length});
    }
  }
  return ConversationMarkdownExporter.export(title,messages,labels);
}
