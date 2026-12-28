// Ported from agent/browser/BrowserActionBatch.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {RunControl,ToolResult} from '../../types';
import {invalidBrowserArgument} from '../../browser';
import {limitBrowserPayload} from './browserPayload';

export interface PageStep extends Record<string,unknown> {action:string;}
export const actions=['get_readable','get_text','get_page_info','screenshot','click','type','fill','scroll'];
const input=(step:PageStep)=>['click','type','fill','scroll'].includes(step.action);
const invalid=():never=>{throw Error('INVALID_ARGUMENT');};
function integer(value:unknown,low:number,high:number):boolean{
  return typeof value==='number'&&Number.isSafeInteger(value)&&value>=low&&value<=high;
}
export function pageSteps(value:unknown):PageStep[]{
  if(!Array.isArray(value)||!value.length||value.length>8)return invalid();
  return value.map(item=>{
    if(!item||typeof item!=='object'||Array.isArray(item))return invalid();
    const step={...item} as PageStep;
    if(!actions.includes(step.action))return invalid();
    if(['click','type','fill'].includes(step.action)){
      if(!integer(step.node_id,0,7999)||typeof step.observation_id!=='string'||!step.observation_id.trim())return invalid();
      if(invalidBrowserArgument(step.action==='click'?'browser_click':'browser_input',step))return invalid();
    }
    if(step.action==='scroll'){
      if(typeof step.direction!=='string'||!['down','up'].includes(step.direction)||!integer(step.amount??600,1,2147483647))return invalid();
    }
    if(['get_readable','get_text'].includes(step.action)){
      if(!integer(step.offset??0,0,200000)||!integer(step.max_chars??8000,256,12000))return invalid();
    }
    return step;
  });
}

export async function runPageSteps(steps:PageStep[],control:RunControl,action:(step:PageStep)=>Promise<ToolResult>):Promise<ToolResult>{
  const records:Record<string,unknown>[]=[];
  let images:ToolResult['images'],priorInput=false,last:ToolResult={ok:false,code:'INVALID_ARGUMENT'};
  for(const [index,step] of steps.entries()){
    await control.checkpoint();
    last=await action(step);
    control.check();
    const summary:Record<string,unknown>={index,action:step.action,ok:last.ok,code:last.code,message:last.message};
    for(const key of ['status','operationMayHaveRun','feedback','outcome','elapsed_ms']){
      if(last.data?.[key]!==undefined)summary[key]=last.data[key];
    }
    records.push(summary);
    if(last.images?.length)images=[last.images[last.images.length-1]];
    if(!last.ok){
      const uncertain=last.data?.operationMayHaveRun===true;
      const data=limitBrowserPayload({...last.data,ok:false,code:last.code,action:'batch',steps:records,
        completed_count:index,failed_index:index,remaining_count:steps.length-index-1,
        operationMayHaveRun:priorInput||uncertain,failed_step_operation_may_have_run:uncertain,automatic_replay:false});
      return {...last,data,images};
    }
    if(input(step))priorInput=true;
  }
  return {...last,images,data:limitBrowserPayload({...last.data,ok:last.ok,action:'batch',steps:records,
    completed_count:records.length,operationMayHaveRun:priorInput,remaining_count:0,automatic_replay:false})};
}
