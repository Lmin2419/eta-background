import test from 'node:test';
import assert from 'node:assert/strict';
import { OpenAIClient, HttpTransport, ModelSettings } from '../../entry/src/main/ets/core/model';
import { RunControl } from '../../entry/src/main/ets/core/types';
import { event } from './support/providerHttpFixture';

const text='Synthetic answer';
type Protocol='chat_completions'|'responses'|'anthropic'|'gemini';
type Counts={input?:number;output?:number;total?:number};
function counters(c:Counts,input:string,output:string,total?:string):Record<string,number>{
  return {...(c.input===undefined?{}:{[input]:c.input}),...(c.output===undefined?{}:{[output]:c.output}),
    ...(c.total===undefined||total===undefined?{}:{[total]:c.total})};
}
function data(value:Record<string,unknown>):string {return 'data: '+JSON.stringify(value)+'\n\n';}
function wire(protocol:Protocol,c:Counts):string {
  if(protocol==='chat_completions'){
    return data({choices:[{delta:{content:text},finish_reason:'stop'}]})+
      data({choices:[],usage:counters(c,'prompt_tokens','completion_tokens','total_tokens')})+'data: [DONE]\n\n';
  }
  if(protocol==='responses'){
    return event('response.completed',{response:{status:'completed',output:[{type:'message',id:'m',content:[{type:'output_text',text}]}],
      usage:counters(c,'input_tokens','output_tokens','total_tokens')}});
  }
  if(protocol==='anthropic'){
    return event('message_start',{message:{usage:counters({input:c.input},'input_tokens','output_tokens')}})+
      event('content_block_start',{index:0,content_block:{type:'text',text}})+event('content_block_stop',{index:0})+
      event('message_delta',{delta:{stop_reason:'end_turn'},usage:counters({output:c.output},'input_tokens','output_tokens')})+
      event('message_stop',{});
  }
  return data({event_type:'step.start',index:0,step:{type:'model_output',content:[{type:'text',text}]}})+data({event_type:'step.stop',index:0})+
    data({event_type:'interaction.completed',interaction:{status:'completed',usage:counters(c,'total_input_tokens','total_output_tokens','total_tokens')}});
}
const cases:Counts[]=[{}, {input:7}, {output:4}, {total:11}, {input:0}, {output:0}, {input:0,output:0,total:0}, {input:7,output:4,total:11}];
for(const protocol of ['chat_completions','responses','anthropic','gemini'] as const){
  test(protocol+' missing token counts never become invented durable zeros',async()=>{
    const settings:ModelSettings={baseUrl:'https://fixture.invalid/v1',protocol,model:'fixture',apiKey:'',screenshots:false,streaming:true};
    for(const candidate of cases){
      let calls=0;
      const transport:HttpTransport={async post(){throw Error('stream fixture only');},async stream(_u,_h,_b,chunk){calls++;chunk(wire(protocol,candidate));},cancel(){}};
      const reply=await new OpenAIClient(settings,transport,[]).complete([{role:'user',content:'Synthetic question'}],new RunControl());
      assert.equal(reply.message.content,text);assert.equal(reply.finishReason,'stop');assert.equal(calls,1);
      if(candidate.input===undefined||candidate.output===undefined)assert.equal(reply.usage,undefined,JSON.stringify(candidate));
      else{assert.equal(reply.usage?.input,candidate.input);assert.equal(reply.usage?.output,candidate.output);assert.ok(Number.isSafeInteger(reply.usage?.total));}
    }
  });
}
test('nonstream Chat Completions follows the same missing-versus-explicit-zero contract',async()=>{
  for(const candidate of cases){
    let calls=0;
    const transport:HttpTransport={async post(){calls++;return JSON.stringify({choices:[{message:{role:'assistant',content:text},finish_reason:'stop'}],usage:counters(candidate,'prompt_tokens','completion_tokens','total_tokens')});},cancel(){}};
    const reply=await new OpenAIClient({baseUrl:'https://fixture.invalid/v1',protocol:'chat_completions',model:'fixture',apiKey:'',screenshots:false,streaming:false},transport,[]).complete([{role:'user',content:'Synthetic question'}],new RunControl());
    assert.equal(calls,1);assert.equal(reply.message.content,text);
    if(candidate.input===undefined||candidate.output===undefined)assert.equal(reply.usage,undefined);
    else assert.deepEqual(reply.usage,{input:candidate.input,output:candidate.output,total:candidate.total});
  }
});
