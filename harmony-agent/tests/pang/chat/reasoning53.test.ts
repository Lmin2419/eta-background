// AgentRunMessageProjector and OpenAiResponsesStream at 263f2bc56.
import test from 'node:test';
import assert from 'node:assert/strict';
import { OpenAiResponsesStream } from '../../../entry/src/main/ets/core/eta/protocol/openAiResponsesProvider';
import { OpenAiChatCompletionsStream } from '../../../entry/src/main/ets/core/eta/protocol/openAiChatCompletionsProvider';
import { AgentRunMessageProjector } from '../../../entry/src/main/ets/core/eta/agentRunMessageProjector';
import { ProviderEvent } from '../../../entry/src/main/ets/core/eta/protocol/providerTypes';
import { RunControl } from '../../../entry/src/main/ets/core/types';

test('partial and final reasoning IDs differ while two equal parts keep separate slots and exactly one correction',()=>{
  const events:ProviderEvent[]=[];
  const stream=new OpenAiResponsesStream(new RunControl(),e=>events.push(e));
  const put=(data:unknown)=>stream.feed('data: '+JSON.stringify(data)+'\n\n');
  for(const i of [0,1]){
    put({type:'response.output_item.added',item:{type:'reasoning',id:'draft'+i},output_index:i});
    put({type:'response.reasoning_summary_text.delta',item_id:'draft'+i,summary_index:0,delta:'first'});
    put({type:'response.reasoning_summary_text.done',item_id:'draft'+i,summary_index:0,text:'first'});
  }
  put({type:'response.completed',response:{status:'completed',output:['first','fixed'].map((text,i)=>({
    type:'reasoning',id:'final'+i,summary:[{type:'summary_text',text}]}))}});
  const result=stream.finish();
  assert.equal(result.reasoning_content,'first\nfixed');
  assert.equal(events.filter(e=>e.type==='BlockStart').length,2);
  assert.deepEqual(events.flatMap(e=>e.type==='BlockEnd'&&e.replaceContent?[[e.index,e.content]]:[]),[[1,'fixed']]);
});
test('whitespace does not create or preserve phantom thinking, interior whitespace stays',()=>{
  const events:ProviderEvent[]=[];
  const stream=new OpenAiChatCompletionsStream(new RunControl(),e=>events.push(e));
  for(const value of ['  ','A',' ','B']){
    stream.feed('data: '+JSON.stringify({choices:[{delta:{reasoning_content:value}}]})+'\n\n');
  }
  stream.feed('data: [DONE]\n\n');
  assert.equal(stream.finish().reasoning_content,'A B');
  assert.equal(events.filter(e=>e.type==='BlockStart').length,1);
  const projector=new AgentRunMessageProjector(()=>100);
  const nothing=projector.appendReasoningDelta('r',1,0,' \n',[]);
  assert.deepEqual(nothing,[]);
  const started=projector.appendReasoningDelta('r',1,0,'abc',nothing);
  assert.deepEqual(projector.finalizeThinkingBlock('r',1,0,' ',started),[]);
  assert.deepEqual(projector.ensureCompletedThinking('r',1,'\t',[]),[]);
});
