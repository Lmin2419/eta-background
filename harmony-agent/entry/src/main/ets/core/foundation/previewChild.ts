// Synthetic provider responses for the home-screen subagent activity preview.
// The controller, parent loop, child loop, tools and persistence remain live.
import { array,object } from '../eta/protocol/providerTypes';

export async function previewChild(body:string,chunk:(event:string)=>boolean|void,cancelled:()=>boolean):Promise<boolean>{
  const request=object(JSON.parse(body));
  const messages=array(request?.messages),last=object(messages[messages.length-1]);
  const value=typeof last?.content==='string'?last.content:object(array(last?.content)[0])?.text;
  const call=(name:string,parameters:object,id:string):void=>{
    const tool={index:0,id,type:'function',function:{name,arguments:JSON.stringify(parameters)}};
    chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[tool]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
  };
  const text=(content:string)=>chunk('data: '+JSON.stringify({choices:[{delta:{content},finish_reason:null}]})+'\n\n');
  const done=()=>chunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}],
    usage:{prompt_tokens:27,prompt_tokens_details:{cached_tokens:8},completion_tokens:15,total_tokens:42}})+'\n\ndata: [DONE]\n\n');
  if(last?.role==='user'&&value==='parallel49'){
    const calls=['天气助手','行程助手'].map((description,index)=>({index,id:'parallel-'+index,type:'function',
      function:{name:'subagent',arguments:JSON.stringify({description,prompt:'核对行程',readonly:true})}}));
    chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:calls},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
    return true;
  }
  if(last?.role==='user'&&(value==='[天气助手]\n核对行程'||value==='[行程助手]\n核对行程')){
    text('核对中。');
    await new Promise(resolve=>setTimeout(resolve,value==='[天气助手]\n核对行程'?6000:3500));
    if(!cancelled()){text('核对完成。');done();}return true;
  }
  if(last?.role==='tool'&&last.tool_call_id==='parallel-1'){
    text('已核对两份报告。');done();return true;
  }
  if(last?.role==='user'&&(value==='child49'||value==='child49stop'||value==='child49error')){
    const prompt=value==='child49stop'?'等待下一份预报':value==='child49error'?'检查只读工具':'整理天气预报';
    call('subagent',{description:'天气助手',prompt,readonly:true,fork:true},'child-preview-49');
    return true;
  }
  if(last?.role==='user'&&value==='[天气助手]\n检查只读工具'){
    call('file_write',{name:'preview',text:'denied'},'child-preview-denied');
    return true;
  }
  if(last?.role==='user'&&value==='[天气助手]\n等待下一份预报'){
    text('正在等待更新。');
    for(let i=0;i<300&&!cancelled();i++)await new Promise<void>(resolve=>setTimeout(resolve,150));
    throw Error('CANCELLED');
  }
  if(last?.role==='user'&&value==='[天气助手]\n整理天气预报'){
    chunk('data: '+JSON.stringify({choices:[{delta:{reasoning_content:'核对预报来源。'},finish_reason:null}]})+'\n\n');
    call('web_search',{query:'Fixture weather'},'child-search-49');
    return true;
  }
  if(last?.role==='tool'&&last.tool_call_id==='child-search-49'){
    text('天气预报：晴。');done();return true;
  }
  if(last?.role==='tool'&&last.tool_call_id==='child-preview-49'){
    text('分身已返回。');done();return true;
  }
  return false;
}
