// Ported from ui/components/AgentToolActivity.kt and AgentLoop.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { toWorkSteps } from '../../../entry/src/main/ets/core/eta/agentWorkSteps';
import { toolActivityMessage } from '../../../entry/src/main/ets/core/eta/model/conversation';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { activeSubagents,browserAction,exitCodeBadge } from '../../../entry/src/main/ets/core/pang/chat/agentToolActivity';

test('two adjacent child calls run together, keep distinct reports in model order and retain both usage counters',async()=>{
  const owner=previewController();await owner.initialize();
  const children=owner.ports.subagents!;
  await children.save({...children.snapshot(),enabled:true});
  const state=owner.snapshot(),chat=state.chat.id;
  let concurrent=0;
  const off=owner.subscribe(()=>{
    const calls=owner.snapshot().chat.messages.filter(item=>item.kind==='tool');
    concurrent=Math.max(concurrent,activeSubagents(calls));
  });
  owner.runtime.start(chat,'parallel49',state.selectedProviderId,'示例模型');
  await owner.runtime.idle();off();
  const grouped=toWorkSteps(owner.snapshot().chat.messages.filter(item=>item.kind==='tool'));
  assert.equal(concurrent,2);assert.equal(grouped.length,1);
  const group=grouped[0];assert.ok(group.kind==='group');assert.equal(group.calls.length,2);
  assert.equal(group.running,false);assert.equal(group.failedCount,0);
  await children.load();
  const activities=group.calls.map(call=>children.activity.get(chat,call.id,true)!);
  assert.deepEqual(activities.map(item=>item.description),['天气助手','行程助手']);
  assert.deepEqual(activities.map(item=>item.status),['completed','completed']);
  assert.notEqual(activities[0].name,activities[1].name);
  assert.deepEqual(children.usageForChat(chat),{count:2,input:54,cached:16,output:30});
});
test('browser actions stay individually accessible and a failed terminal badge reads only first-line status',()=>{
  const tools=['subagent','browser_use','browser_use','subagent'].map((tool,i)=>toolActivityMessage('a'+i,tool,'Running'));
  assert.equal(toWorkSteps(tools).length,4);
  assert.ok(browserAction('browser_use'));assert.ok(!browserAction('subagent'));
  for(const text of ['退出码 -7','EXIT CODE -7','結束代碼 -7']){
    assert.equal(exitCodeBadge(toolActivityMessage('t','run_command','Failed','',null,text)),-7);
    assert.equal(exitCodeBadge(toolActivityMessage('t','run_command','Success','',null,text)),undefined);
    assert.equal(exitCodeBadge(toolActivityMessage('t','file_read','Failed','',null,text)),undefined);
    assert.equal(exitCodeBadge(toolActivityMessage('t','bash','Failed','',null,'unavailable\n'+text)),undefined);
  }
});
