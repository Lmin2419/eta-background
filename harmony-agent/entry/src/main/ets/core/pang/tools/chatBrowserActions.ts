// Ported from agent/browser/{BrowserActionBatch,BrowserDomScripts}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {BrowserTools} from '../../browser';
import {actions,PageStep,pageSteps,runPageSteps} from '../../eta/browser/browserBatch';
import {ChatTools} from '../../foundation/chatTools';
import type {ApproveTool} from '../../foundation/productTools';
import {tool,field} from '../../model';
import {ToolResult} from '../../types';

const read={offset:field('integer','正文起点'),max_chars:field('integer','单页 256 到 12000 字符')};
const scroll={direction:{type:'string',enum:['up','down']},amount:field('integer','滚动像素，默认 600')};
const definitions=[
  tool('browser_readable','读取当前助手网页的可见正文和链接。续读请使用 next_offset。',read,[]),
  tool('browser_scroll','经确认滚动当前助手网页，并报告是否到达边界。',scroll,['direction']),
  tool('browser_batch','同一页执行至多 8 步。输入、点击需要 browser_read 的现有观察编号，页面改变后停止。',{
    actions:{type:'array',minItems:1,maxItems:8,items:{type:'object',required:['action'],properties:{
      action:{type:'string',enum:actions},...read,...scroll,node_id:field('integer','已观察的节点编号'),
      observation_id:field('string','当前观察编号'),text:field('string','输入文字')
    }}}
  },['actions'])
];

export function chatBrowserActions(tools:BrowserTools,companion:ChatTools,available:()=>boolean,approve:ApproveTool,
  currentUrl:()=>string):ChatTools{
  return {definitions:available()?definitions:[],device:{
    invalidate(){tools.invalidate();},
    async execute(name,args,control){
      await control.checkpoint();
      let steps:PageStep[];
      try{
        if(name==='browser_batch')steps=pageSteps(args.actions);
        else if(name==='browser_scroll'||name==='browser_readable')
          steps=pageSteps([{...args,action:name==='browser_scroll'?'scroll':'get_readable'}]);
        else return {ok:false,code:'UNKNOWN_TOOL'};
      }catch{return {ok:false,code:'INVALID_ARGUMENT'};}
      if(!available())return {ok:false,code:'BROWSER_CLOSED'};
      const initial=currentUrl(),generation=tools.generation;
      if(!initial||initial==='about:blank')return {ok:false,code:'BROWSER_EMPTY'};
      const samePage=()=>available()&&generation===tools.generation&&currentUrl()===initial;
      const action=async(step:PageStep):Promise<ToolResult>=>{
        if(!samePage())return {ok:false,code:'SCRIPT_CONTEXT_CHANGED'};
        if(step.action==='screenshot')return companion.device.execute('browser_snapshot',{},control);
        if(['type','fill','click'].includes(step.action))
          return companion.device.execute(step.action==='click'?'browser_click':'browser_input',step,control);
        if(step.action==='get_page_info'){
          const result=await companion.device.execute('browser_read',{max_chars:256},control);
          if(!result.ok)return result;
          const page=result.data?.page as Record<string,unknown>;
          return {ok:true,data:{url:page.url,title:page.title}};
        }
        if(step.action==='scroll'){
          if(!await approve('滚动当前助手网页',{direction:step.direction,amount:step.amount??600}))return {ok:false,code:'DENIED'};
          control.check();
          if(!samePage())return {ok:false,code:'SCRIPT_CONTEXT_CHANGED'};
        }
        return tools.inspectPage(step.action,step,control);
      };
      return name==='browser_batch'?runPageSteps(steps,control,action):action(steps[0]);
    }
  }};
}
