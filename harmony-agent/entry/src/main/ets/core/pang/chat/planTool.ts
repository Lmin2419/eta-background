// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/tool/PlanTool.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatStep } from '../../conversations';
import type { ChatTools } from '../../foundation/chatTools';
import type { ToolResult } from '../../types';
import type { AgentWorkStep } from '../../eta/agentWorkSteps';

export interface PlanProgress { current:number;total:number;text:string }
export type PlanStatus='todo'|'doing'|'done'|'skipped';
export interface PlanStep {text:string;status:PlanStatus}
const glyphs:Record<PlanStatus,string>={todo:'○',doing:'▸',done:'✓',skipped:'–'};
const statuses:PlanStatus[]=['todo','doing','done','skipped'];
const maxSteps=8,summaryChars=24;
function clip(text:string,chars:number):string{return text.slice(0,chars).replace(/[\ud800-\udbff]$/,'');}
function readSteps(args:Record<string,unknown>):PlanStep[]{
  if(!Array.isArray(args.steps))return [];
  const result:PlanStep[]=[];
  for(const item of args.steps.slice(0,maxSteps)){
    const raw=typeof item==='string'?{text:item}:item;
    if(!raw||typeof raw.text!=='string')continue;
    const text=clip(raw.text.trim().replace(/\s+/g,' '),60);
    const status=statuses.find(s=>s===String(raw.status||'').trim().toLowerCase())||'todo';
    if(text)result.push({text,status});
  }
  return result;
}
export function planSummary(args:Record<string,unknown>):string{
  return readSteps(args).map(s=>glyphs[s.status]+clip(s.text,summaryChars)).join('\n');
}
export function fromPlanSummary(summary:string,strict=false):PlanStep[]{
  const rows=summary.split(/[\r\n]/).filter(row=>!!row.trim());
  if(strict&&rows.length>maxSteps)return [];
  const result:PlanStep[]=[];
  for(const line of rows){
    const clean=line.trim(),mark=statuses.find(s=>glyphs[s]===clean[0]);
    const text=mark?clean.slice(1).trim():clean;
    if(strict&&(!mark||!text))return [];
    result.push({text,status:mark||'todo'});
  }
  return result;
}
export function planDone(steps:readonly PlanStep[]):number{
  return steps.filter(step=>step.status==='done'||step.status==='skipped').length;
}
function executePlan(args:Record<string,unknown>):ToolResult{
  const steps=readSteps(args);
  if(!steps.length)return {ok:false,code:'INVALID_ARGUMENT',message:'steps 不能为空：每步给 text 和 status'};
  const current=steps.findIndex(s=>s.status==='doing');
  return {ok:true,data:{total:steps.length,done:planDone(steps),current:current>=0?current+1:null}};
}
export function planTools():ChatTools{
  const step={type:'object',properties:{text:{type:'string',maxLength:60,description:'这一步做什么，一句话'},
    status:{type:'string',enum:statuses.slice()}},required:['text','status']};
  return {definitions:[{type:'function',function:{name:'update_plan',
    description:'计划清单：多步任务开始前列出完整步骤，执行中更新整份清单，标明 todo、doing、done 或 skipped。最多 8 步。简单问答和一两步的事无需列计划。',
    parameters:{type:'object',properties:{steps:{type:'array',maxItems:maxSteps,items:step}},required:['steps']}}}],
    device:{invalidate(){},async execute(name,args,control){
      control.check();
      return name==='update_plan'?executePlan(args):{ok:false,code:'UNKNOWN_TOOL'};
    }}};
}
export function planForWork(step:AgentWorkStep):PlanStep[]{
  const last=step.kind==='group'?step.calls[step.calls.length-1]:step.message;
  if(last?.kind!=='tool'||last.toolName!=='update_plan'||last.status==='Failed')return [];
  return fromPlanSummary(last.argumentsSummary);
}
/** Only inspect typed, bounded summaries. Do not derive widget metadata from prose or diagnostic output. */
export function planProgress(steps:readonly ChatStep[]):PlanProgress|undefined{
  for(let i=steps.length-1;i>=0;i--){
    const event=steps[i];
    if(event.tool!=='update_plan'||event.status!=='completed')continue;
    if(!event.argsLength||!event.detail||event.argsLength>event.detail.length)return;
    const list=fromPlanSummary(event.detail.slice(0,event.argsLength),true);
    const active=list.findIndex(s=>s.status==='doing');
    const index=active<0?list.findIndex(s=>s.status==='todo'):active;
    if(index<0)return;
    return {current:index+1,total:list.length,text:list[index].text};
  }
  return;
}
