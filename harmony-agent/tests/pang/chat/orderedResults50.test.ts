// Ported from AgentLoop.kt and AgentToolActivity.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { AgentLoop } from '../../../entry/src/main/ets/core/loop';
import type { ModelClient,RunEvent } from '../../../entry/src/main/ets/core/types';

test('out-of-order child reports reach model history exactly once in call order, with matching source order',async()=>{
  const journal:RunEvent[]=[],finished:number[]=[];
  const sources=[{url:'https://first.example/',title:'A'},{url:'https://second.example/',title:'B'}];
  let count=0,unblock=()=>{};
  const first=new Promise<void>(resolve=>{unblock=resolve;});
  const model:ModelClient={cancel(){},async complete(messages,_control,onText){
    if(++count===1)return {finishReason:'tool_calls',message:{role:'assistant',content:null,
      tool_calls:[0,1].map(index=>({id:'c'+index,type:'function' as const,
        function:{name:'subagent',arguments:JSON.stringify({index})}}))}};
    assert.deepEqual(messages.filter(m=>m.role==='tool').map(m=>m.tool_call_id),['c0','c1']);
    onText?.('ordered');
    return {finishReason:'stop',message:{role:'assistant',content:'ordered'}};
  }};
  const loop=new AgentLoop(model,{invalidate(){},async execute(_,args){
    const index=Number(args.index);
    if(!index)await first;else unblock();
    finished.push(index);
    return {ok:true,data:{sources:[sources[index]]}};
  }},()=>{},{allowDevice:false,allowedTools:['subagent'],journal:async event=>{journal.push(event);}});
  assert.equal(await loop.run('parallel'), 'ordered');
  assert.deepEqual(finished,[1,0]);
  assert.deepEqual(journal.find(event=>event.kind==='reply')?.sources,sources);
  assert.equal(count,2);
});
