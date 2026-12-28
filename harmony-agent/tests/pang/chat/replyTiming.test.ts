import test from 'node:test';
import assert from 'node:assert/strict';
import { replyTiming } from '../../../entry/src/main/ets/core/eta/presentation/messageUsageLine';
import { usageOf,sumUsage } from '../../../entry/src/main/ets/core/usage';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { OpenAIClient } from '../../../entry/src/main/ets/core/model';

test('A12 decode starts at the first delta, aggregates measured calls only, survives reload and toggle',async()=>{
  let now=1;
  const client=new OpenAIClient({model:'demo',baseUrl:'https://model.example/v1',apiKey:'',screenshots:false,streaming:true,
    elapsedClock:()=>now},{cancel(){},post:async()=>'',async stream(_url,_headers,_body,onChunk){
      now=1000;
      onChunk('data: '+JSON.stringify({choices:[{delta:{content:'reply'},finish_reason:null}]})+'\n\n');
      now=1500;
      onChunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}],usage:{prompt_tokens:4,completion_tokens:3,total_tokens:7}})+'\n\ndata: [DONE]\n\n');
    }},[]);
  const reply=await client.complete([{role:'user',content:'request'}],new RunControl());
  assert.equal(reply.usage?.decodeMs,500);
  const recorded=sumUsage(reply.usage,{input:50,output:200,total:250});
  const restored=usageOf(JSON.parse(JSON.stringify(recorded)))!;
  assert.equal(restored.output,203);
  assert.equal(replyTiming(2000,restored.decodeMs,restored.decodeTokens,true),'6 tok/s · 2s');
  assert.equal(replyTiming(2000,restored.decodeMs,restored.decodeTokens,false),'');
  assert.equal(replyTiming(null,500,3,true),'');
  assert.equal(replyTiming(700,0,3,true),'700ms');
});
