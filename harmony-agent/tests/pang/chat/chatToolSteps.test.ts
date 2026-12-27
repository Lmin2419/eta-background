import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationRunProjection } from '../../../entry/src/main/ets/core/eta/foundationRunProjection';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { chatToolSteps } from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import { workSummary } from '../../../entry/src/main/ets/core/eta/agentWorkSteps';

test('preview chat shows the running tool then its result and final answer under stable step identity',async()=>{
  const controller=previewController();
  await controller.initialize();
  const state=controller.snapshot(), id=state.chat.id;
  const seen=new Map<string,string>();
  const off=controller.subscribe(()=>{
    for(const m of controller.snapshot().chat.messages)if(m.kind==='tool')seen.set(m.status,m.id);
  });
  try{
    controller.runtime.start(id,'search-fixture-45',state.selectedProviderId,'示例模型');
    await controller.runtime.idle();
    const messages=controller.snapshot().chat.messages;
    assert.deepEqual(messages.map(m=>m.kind),['user','tool','assistant']);
    assert.deepEqual([...seen.keys()],['Running','Success']);
    assert.equal(seen.get('Running'),seen.get('Success'));
    const m=messages.find(m=>m.kind==='tool')!;
    assert.equal(m.argumentsSummary,'Fixture weather');
    assert.equal(m.resultSummary,'Fixture forecast: sunny');
    assert.match(controller.snapshot().chat.rows[0].reply,/这是预览数据/);
  }finally{off();await controller.flush();}
});

test('failed and interrupted steps survive reload without replaying or exposing remote tool IDs',async()=>{
  let raw='',serial=0;
  const storage={read:async()=>raw,write:async(value:string)=>{raw=value;}};
  const load=async()=>{
    const repo=new ConversationRepository(storage,()=>String(++serial));
    await repo.load();
    return repo;
  };
  const repo=await load(), id=await repo.create();
  const turn=await repo.begin(id,'weather','model','preview','chat');
  const projection=new FoundationRunProjection(turn.turnId,()=>0,()=>{});
  const search={kind:'tool',text:'',stepId:'step_0_0',toolName:'web_search',detail:'weather\ntoday'};
  const events=[search,{...search,kind:'error',detail:'offline'}, {...search,stepId:'step_0_1',toolName:'mcp_fixture',detail:'remote'}];
  for(const event of events){
    await repo.step(id,turn.turnId,event);
    projection.step(event,event.detail);
  }
  assert.deepEqual(workSummary(projection.messages()),{thinkingCount:0,toolCount:2,failedCount:1});
  projection.finish();
  projection.step({...search,kind:'result'},'late');
  const restored=chatToolSteps((await load()).get(id)).get(turn.turnId)!;
  assert.deepEqual(restored,projection.messages());
  assert.deepEqual(restored.map(m=>m.status),['Failed','Unknown']);
  assert.equal(restored[0].argumentsSummary,search.detail);
  assert.equal(restored[0].resultSummary,'offline');
  assert.doesNotMatch(raw,/mcp_fixture/);
});
